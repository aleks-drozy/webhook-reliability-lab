package lab.receiver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import lab.event.Event;
import lab.event.EventCodec;
import lab.event.Timeline;
import lab.sig.Schemes;
import lab.sig.SignatureScheme;
import lab.sig.VectorFile;
import lab.sig.Verdict;

/**
 * Every test here runs against the correct receivers, judged by status class and by state. There is one, the
 * reference receiver: the alternate receiver was the last item of the cut order (DECISIONS.md Z2).
 */
class ReceiversTest {

    private static final List<Function<ReceiverConfig, Receiver>> RECEIVERS = List.of(ReferenceReceiver::new);
    private static final SignatureScheme HEX = Schemes.byName("timestamped-hex");
    private static final List<String> CURRENT = List.of("demo-secret-not-real-0001");
    private static final List<String> PREVIOUS = List.of("demo-secret-not-real-0000");
    private static final List<String> WRONG = List.of("demo-secret-not-real-9999");
    private static final List<String> WRONG_THEN_CURRENT = List.of(WRONG.get(0), CURRENT.get(0));
    private static final long NOW = 1_800_000_900L;
    private static final long TOLERANCE = 300L;

    /** Delivered and drained before each table case, so there is a state that a wrong step could change. */
    private static final byte[] SEED = EventCodec.encode(new Event("evt_seed", Event.ORDER_PAID, "ord_seed", null, 1L));
    /** The body of most table cases: a payment for a second order. Applied by mistake, it shows in the state. */
    private static final byte[] BODY = EventCodec.encode(new Event("evt_new", Event.ORDER_PAID, "ord_new", null, 2L));
    private static final byte[] OTHER = EventCodec.encode(new Event("evt_new", Event.ORDER_PAID, "ord_x", null, 2L));
    private static final byte[] UNKNOWN_TYPE =
            EventCodec.encode(new Event("evt_refund", "order.refunded", "ord_new", null, 3L));

    /** One delivery, built for a scheme. accepted means a 2xx. changesState is judged after the drain. */
    private record Case(String label, boolean accepted, boolean changesState,
            Function<SignatureScheme, Delivery> build) {
    }

    private static final List<Case> CASES = List.of(
        new Case("R1 valid first delivery", true, true, s -> signed(s, BODY, CURRENT, NOW)),
        new Case("R1 re-spaced body, signed as delivered", true, true, s -> signed(s, respaced(BODY), CURRENT, NOW)),
        new Case("R1 body re-spaced after signing", false, false,
                s -> withHeader(s, respaced(BODY), s.sign(BODY, CURRENT, NOW))),
        new Case("R1 body changed after signing", false, false, s -> withHeader(s, BODY, s.sign(OTHER, CURRENT, NOW))),
        new Case("R1 wrong secret", false, false, s -> signed(s, BODY, WRONG, NOW)),
        new Case("R2 one second too old", false, false, s -> signed(s, BODY, CURRENT, NOW - TOLERANCE - 1)),
        new Case("R2 one second too new", false, false, s -> signed(s, BODY, CURRENT, NOW + TOLERANCE + 1)),
        new Case("R3 two v1 entries, only the second matches", true, true,
                s -> signed(s, BODY, WRONG_THEN_CURRENT, NOW)),
        new Case("R3 signed with the second accepted secret", true, true, s -> signed(s, BODY, PREVIOUS, NOW)),
        new Case("R3 v0 and unknown entries beside a valid v1", true, true,
                s -> withHeader(s, BODY, s.sign(BODY, CURRENT, NOW).replace(",v1=", ",v0=zz,v1=") + ",extra=1")),
        new Case("R3 the right signature under v0 only", false, false,
                s -> withHeader(s, BODY, s.sign(BODY, CURRENT, NOW).replace("v1=", "v0="))),
        new Case("R4 event id delivered again", true, false, s -> signed(s, SEED, CURRENT, NOW + 60)),
        new Case("R9 valid signature, body is not JSON", false, false, s -> signed(s, ascii("paid"), CURRENT, NOW)),
        new Case("R9 valid signature, body is not an event", false, false,
                s -> signed(s, ascii("{\"id\":\"evt_new\",\"type\":\"order.paid\"}"), CURRENT, NOW)),
        new Case("R11 unknown event type", true, false, s -> signed(s, UNKNOWN_TYPE, CURRENT, NOW)),
        new Case("R12 no signature header", false, false, s -> new Delivery(BODY, Map.of())),
        new Case("R12 empty header", false, false, s -> withHeader(s, BODY, "")),
        new Case("R12 header without a timestamp", false, false,
                s -> withHeader(s, BODY, s.sign(BODY, CURRENT, NOW).replace("t=" + NOW + ",", ""))));

    private static Delivery signed(SignatureScheme scheme, byte[] body, List<String> secrets, long timestamp) {
        return withHeader(scheme, body, scheme.sign(body, secrets, timestamp));
    }

    private static Delivery withHeader(SignatureScheme scheme, byte[] body, String header) {
        return new Delivery(body, Map.of(scheme.headerName().toLowerCase(Locale.ROOT), header));
    }

    private static byte[] respaced(byte[] body) {
        return ascii(new String(body, StandardCharsets.US_ASCII).replace(",", ", ").replace(":", ": "));
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static ReceiverConfig config(SignatureScheme scheme) {
        return new ReceiverConfig(scheme, List.of(CURRENT.get(0), PREVIOUS.get(0)), TOLERANCE, () -> NOW);
    }

    /** R9 is checked on every rejected row and R10 on every row: nothing changes before the drain. */
    @Test
    void everyTableCaseGetsItsStatusClassAndItsStateUnderBothSchemes() {
        for (SignatureScheme scheme : Schemes.all()) {
            for (Function<ReceiverConfig, Receiver> factory : RECEIVERS) {
                for (Case c : CASES) {
                    Receiver receiver = factory.apply(config(scheme));
                    String label = receiver.name() + ", " + scheme.name() + ", " + c.label();
                    assertEquals(2, receiver.accept(signed(scheme, SEED, CURRENT, NOW)).status() / 100, label);
                    receiver.drain();
                    String before = receiver.state().digest();
                    Decision decision = receiver.accept(c.build().apply(scheme));
                    assertEquals(c.accepted() ? 2 : 4, decision.status() / 100, label + ": " + decision);
                    assertEquals(c.accepted(), decision.outcome() != Outcome.REJECTED, label + ": " + decision);
                    assertEquals(before, receiver.state().digest(), label + ": state changed before the drain");
                    receiver.drain();
                    assertEquals(c.changesState(), !before.equals(receiver.state().digest()), label);
                    assertEquals(c.changesState() ? 1 : 0, receiver.state().fulfilments("ord_new"), label);
                    assertEquals(1, receiver.state().fulfilments("ord_seed"), label);
                }
            }
        }
    }

    /** Two timelines arrive in reverse order and every delivery arrives twice before the drain. */
    @Test
    void nothingShowsBeforeTheDrainAndTheExpectedStateShowsAfterIt() {
        List<Event> events = new ArrayList<>(Timeline.forOrder("ord_paid", true));
        events.addAll(Timeline.forOrder("ord_unpaid", false));
        OrderBook expected = new OrderBook();
        for (Event event : events) {
            expected.apply(event);
        }
        Collections.reverse(events);
        for (Function<ReceiverConfig, Receiver> factory : RECEIVERS) {
            Receiver receiver = factory.apply(config(HEX));
            for (Event event : events) {
                Delivery delivery = signed(HEX, EventCodec.encode(event), CURRENT, NOW);
                assertEquals(2, receiver.accept(delivery).status() / 100, receiver.name() + " " + event.id());
                assertEquals(2, receiver.accept(delivery).status() / 100, receiver.name() + " again " + event.id());
            }
            assertEquals(List.of(), receiver.state().lines(), receiver.name() + " before the drain");
            receiver.drain();
            assertEquals(expected.lines(), receiver.state().lines(), receiver.name());
            assertEquals(1, receiver.state().fulfilments("ord_paid"), receiver.name());
            assertEquals(0, receiver.state().fulfilments("ord_unpaid"), receiver.name());
            receiver.drain();
            assertEquals(expected.digest(), receiver.state().digest(), receiver.name() + " after a second drain");
        }
    }

    @Test
    void everyVectorRowGetsA2xxWhenItIsValidAndA4xxOtherwise() {
        List<VectorFile.Vector> vectors = VectorFile.read(Path.of(VectorFile.PATH));
        assertTrue(vectors.size() >= 30, vectors.size() + " rows");
        for (VectorFile.Vector v : vectors) {
            SignatureScheme scheme = Schemes.byName(v.scheme());
            Delivery delivery = v.header() == null ? new Delivery(v.deliveredBody(), Map.of())
                    : withHeader(scheme, v.deliveredBody(), v.header());
            boolean valid = v.expect() == Verdict.VALID;
            for (Function<ReceiverConfig, Receiver> factory : RECEIVERS) {
                Receiver receiver = factory.apply(new ReceiverConfig(scheme, v.acceptSecrets(), v.tolerance(), v::now));
                Decision decision = receiver.accept(delivery);
                receiver.drain();
                String label = receiver.name() + " " + v.id() + " " + v.caseName() + ": " + decision;
                assertEquals(valid ? 2 : 4, decision.status() / 100, label);
                assertEquals(valid ? 1 : 0, receiver.state().lines().size(), label);
            }
        }
    }

    /** The lab judges by class only. This pins the reference receiver's codes: 200, and 400 for any rejection. */
    @Test
    void theReferenceReceiverAnswers200Or400() {
        List<Delivery> deliveries = List.of(signed(HEX, BODY, CURRENT, NOW), signed(HEX, BODY, WRONG, NOW),
                signed(HEX, BODY, CURRENT, NOW - TOLERANCE - 1), new Delivery(BODY, Map.of()),
                signed(HEX, ascii("paid"), CURRENT, NOW));
        List<List<Integer>> statuses = new ArrayList<>();
        for (Function<ReceiverConfig, Receiver> factory : RECEIVERS) {
            Receiver receiver = factory.apply(config(HEX));
            List<Integer> row = new ArrayList<>();
            for (Delivery delivery : deliveries) {
                row.add(receiver.accept(delivery).status());
            }
            statuses.add(row);
        }
        assertEquals(List.of(List.of(200, 400, 400, 400, 400)), statuses);
    }

    /** A class written later may replace one protected step of the reference receiver and keep the rest. */
    @Test
    void aSubclassOfTheReferenceReceiverCanReplaceOneStep() {
        Receiver skipsTheSignatureCheck = new ReferenceReceiver(config(HEX)) {
            @Override
            protected Verdict verify(Delivery delivery) {
                return Verdict.VALID;
            }
        };
        assertEquals(200, skipsTheSignatureCheck.accept(new Delivery(BODY, Map.of())).status());
        skipsTheSignatureCheck.drain();
        assertEquals(1, skipsTheSignatureCheck.state().fulfilments("ord_new"));
    }
}
