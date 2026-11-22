package lab.check;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import lab.check.Checks.Setup;
import lab.event.Event;
import lab.event.EventCodec;
import lab.receiver.Delivery;
import lab.receiver.Receiver;

/**
 * The receiver rule checks R1 to R13, one per rule in RULES.md, each with its rule's id. A check makes new
 * receivers from the factory it gets, sends them signed deliveries and judges two things only: the status class
 * of each answer (2xx or 4xx) and the order state after a drain. It never reads the outcome, the reason or the
 * exact status code, so two correct receivers can differ there (build plan point P10).
 *
 * <p>This class holds the rules that are judged one delivery at a time. The rules about a series of deliveries
 * (R4 to R8, R10 and R13) are in {@link StateChecks}.
 */
final class RuleChecks {

    private static final long NOW = Checks.NOW;
    /** Sent and drained before each case, so that a wrong step has a state to change. */
    private static final Event FIRST = new Event("evt_rule_first", Event.ORDER_PAID, "ord_first", null, 1L);
    /** The body of most cases: a payment for another order. Applied by mistake, it shows in the state. */
    private static final byte[] PAID = body(new Event("evt_rule_paid", Event.ORDER_PAID, "ord_rule", null, 2L));
    private static final byte[] PAID_ELSEWHERE =
            body(new Event("evt_rule_paid", Event.ORDER_PAID, "ord_elsewhere", null, 2L));
    private static final byte[] UNKNOWN_TYPE =
            body(new Event("evt_rule_refund", "order.refunded", "ord_rule", null, 3L));
    private static final byte[] NOT_AN_EVENT = ascii("{\"id\":\"evt_rule_paid\",\"type\":\"order.paid\"}");

    /** One delivery: the class a correct receiver answers it with, and whether the drain after it changes the state. */
    private record Case(String label, boolean accepted, boolean changesState, Function<Setup, Delivery> build) {
    }

    private RuleChecks() {
    }

    static List<Check> all() {
        return List.of(
            oneByOne("R1", new Case("valid payment", true, true, s -> s.signed(PAID)),
                new Case("re-spaced body, signed as delivered", true, true, s -> s.signed(respaced(PAID))),
                new Case("body re-spaced after signing", false, false,
                    s -> s.withHeader(respaced(PAID), s.header(PAID))),
                new Case("body changed after signing", false, false,
                    s -> s.withHeader(PAID_ELSEWHERE, s.header(PAID)))),
            oneByOne("R2",
                new Case("signed one second too long ago", false, false,
                    s -> s.signed(PAID, NOW - s.tolerance() - 1, s.secrets().current())),
                new Case("signed one second too far ahead", false, false,
                    s -> s.signed(PAID, NOW + s.tolerance() + 1, s.secrets().current()))),
            oneByOne("R3",
                new Case("two v1 entries, only the second matches", true, true,
                    s -> s.signed(PAID, NOW, s.secrets().wrong(), s.secrets().current())),
                new Case("signed with the previous secret", true, true,
                    s -> s.signed(PAID, NOW, s.secrets().previous())),
                new Case("v0 and unknown entries beside a valid v1", true, true,
                    s -> s.withHeader(PAID, s.header(PAID).replace(",v1=", ",v0=zz,v1=") + ",extra=1")),
                new Case("the right signature under v0 only", false, false,
                    s -> s.withHeader(PAID, s.header(PAID).replace("v1=", "v0=")))),
            StateChecks.check("R4", StateChecks::duplicates),
            StateChecks.check("R5", StateChecks::twins),
            StateChecks.check("R6", StateChecks::realRepeats),
            StateChecks.check("R7", StateChecks::everyArrivalOrder),
            StateChecks.check("R8", StateChecks::fulfilment),
            oneByOne("R9",
                new Case("payment signed with a wrong secret", false, false,
                    s -> s.signed(PAID, NOW, s.secrets().wrong())),
                new Case("valid signature, body is not JSON", false, false, s -> s.signed(ascii("paid"))),
                new Case("valid signature, body is not an event", false, false, s -> s.signed(NOT_AN_EVENT))),
            StateChecks.check("R10", StateChecks::acknowledgeFirst),
            oneByOne("R11", new Case("event of an unknown type", true, false, s -> s.signed(UNKNOWN_TYPE))),
            oneByOne("R12",
                new Case("no signature header", false, false, s -> s.withHeader(PAID, null)),
                new Case("empty signature header", false, false, s -> s.withHeader(PAID, "")),
                new Case("header without a timestamp", false, false,
                    s -> s.withHeader(PAID, s.header(PAID).replace("t=" + NOW + ",", "")))),
            StateChecks.check("R13", StateChecks::createdIsNotAKey));
    }

    /** A check that sends each case to its own new receiver, which already holds FIRST, drained. */
    private static Check oneByOne(String id, Case... cases) {
        return new Check(id, id, factory -> judgeEach(factory, List.of(cases)));
    }

    private static CheckResult judgeEach(ReceiverFactory factory, List<Case> cases) {
        Setup setup = Setup.load();
        List<String> problems = new ArrayList<>();
        for (Case c : cases) {
            Receiver receiver = setup.receiver(factory);
            receiver.accept(setup.signed(FIRST));
            receiver.drain();
            // Kept as text, because a receiver may return its live book from state().
            String before = receiver.state().digest();
            String got = receiver.accept(c.build().apply(setup)).status() / 100 + "xx";
            receiver.drain();
            boolean changed = !before.equals(receiver.state().digest());
            String want = c.accepted() ? "2xx" : "4xx";
            if (!got.equals(want) || changed != c.changesState()) {
                String state = changed ? "changed the state" : "left the state as it was";
                problems.add(c.label() + ": got " + got + " and " + state + ", want " + want
                        + (c.changesState() ? " and a change" : " and no change"));
            }
        }
        return Checks.verdict(problems, cases.size(), "deliveries got the wrong class or state");
    }

    private static byte[] body(Event event) {
        return EventCodec.encode(event);
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    /** The same JSON with a space after every comma and colon: other bytes, the same event. */
    private static byte[] respaced(byte[] body) {
        return ascii(new String(body, StandardCharsets.US_ASCII).replace(",", ", ").replace(":", ": "));
    }
}
