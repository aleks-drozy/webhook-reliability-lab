package lab.check;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import lab.event.Event;
import lab.receiver.OrderBook;
import lab.receiver.Receiver;
import lab.receiver.ReceiverConfig;
import lab.sender.FaultKind;
import lab.sender.FaultSchedule;
import lab.sender.Planned;
import lab.sender.Secrets;
import lab.sig.SignatureScheme;

/**
 * One seeded run of the lab against one receiver. It builds the schedule for the seed, sets one injected clock
 * to each delivery's sendAt before delivering it (there are no sleeps), drains at seeded points and at the end,
 * and then judges the invariants I1 to I6. A wrong result is FAIL and an exception thrown by the receiver is
 * ERROR for every invariant the run had not judged yet. Every message starts with the seed.
 *
 * <p>I3 drains just before and just after each delivery that must be rejected, so a rejected delivery whose
 * effect would only show at a drain is seen too. Rule R10 lets a receiver be drained at any point. A delivery
 * that must be accepted but is answered 4xx is judged across accept alone, because draining after it would also
 * apply the earlier deliveries still queued (round 2, review of 2026-11-22, DECISIONS.md W).
 *
 * <p>The receiver accepts the current secret only, so a rolled delivery is accepted for the one v1 entry that
 * matches, wherever it is. The secrets, the tolerance and the default scheme come from the example config.
 */
public final class LabRun {

    private final long seed;
    private final List<Planned> schedule;
    private final AtomicLong clock = new AtomicLong(FaultSchedule.START);
    private final ReceiverConfig config;
    private final Map<String, CheckResult> results = new HashMap<>();
    private final Map<FaultKind, Integer> sent = new EnumMap<>(FaultKind.class);
    private final Map<FaultKind, Integer> asExpected = new EnumMap<>(FaultKind.class);

    private LabRun(long seed, SignatureScheme scheme, Secrets.Config settings) {
        long tolerance = settings.toleranceSec();
        if (tolerance < FaultSchedule.MAX_AGE_ACCEPTED || tolerance > FaultSchedule.MIN_SKEW_REJECTED) {
            throw new IllegalArgumentException("the schedule needs a tolerance from " + FaultSchedule.MAX_AGE_ACCEPTED
                    + " to " + FaultSchedule.MIN_SKEW_REJECTED + " seconds, not " + tolerance);
        }
        this.seed = seed;
        this.schedule = FaultSchedule.build(seed, scheme, settings.secrets());
        this.config = new ReceiverConfig(scheme, List.of(settings.secrets().current()), tolerance, clock::get);
        for (FaultKind kind : FaultKind.values()) {
            sent.put(kind, 0);
            asExpected.put(kind, 0);
        }
    }

    /** One run with the scheme named in the example config. */
    public static RunResult run(long seed, ReceiverFactory factory) {
        return run(seed, Secrets.load(Path.of(Secrets.EXAMPLE_FILE)).scheme(), factory);
    }

    public static RunResult run(long seed, SignatureScheme scheme, ReceiverFactory factory) {
        return new LabRun(seed, scheme, Secrets.load(Path.of(Secrets.EXAMPLE_FILE))).judgeAll(factory);
    }

    private RunResult judgeAll(ReceiverFactory factory) {
        String error = "not judged";
        try {
            Receiver receiver = factory.create(config);
            deliverAll(receiver);
            receiver.drain();
            // A receiver may return its live book from state(), so the digest is kept as a string.
            String digest = judgeEndState(receiver.state());
            replayAll(receiver, digest);
        } catch (RuntimeException e) {
            error = "the receiver threw " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        Map<String, CheckResult> invariants = new LinkedHashMap<>();
        for (String id : RunResult.INVARIANT_IDS) {
            invariants.put(id, results.getOrDefault(id, new CheckResult(Status.ERROR, "seed " + seed + ": " + error)));
        }
        return new RunResult(seed, Collections.unmodifiableMap(invariants), Collections.unmodifiableMap(sent),
                Collections.unmodifiableMap(asExpected));
    }

    /** Delivers the schedule once and judges I3 and I4. */
    private void deliverAll(Receiver receiver) {
        // The complement of the seed, so the drain points come from the seed but not from the schedule's numbers.
        Random drains = new Random(~seed);
        List<String> wrongClass = new ArrayList<>();
        List<String> changedState = new ArrayList<>();
        int rejected = 0;
        for (int i = 0; i < schedule.size(); i++) {
            Planned p = schedule.get(i);
            // The seeded drain points, plus a drain before each delivery that must be rejected (I3). The random
            // number is drawn first every time, so the seeded points are the same as before that drain was added.
            if (drains.nextInt(4) == 0 || !p.expectAccept()) {
                receiver.drain();
            }
            clock.set(p.sendAt());
            String before = receiver.state().digest();
            int status = receiver.accept(p.delivery()).status();
            String where = "delivery " + i + " " + p.kind();
            sent.merge(p.kind(), 1, Integer::sum);
            if (status / 100 == (p.expectAccept() ? 2 : 4)) {
                asExpected.merge(p.kind(), 1, Integer::sum);
            } else {
                wrongClass.add(where + " expected " + p.kind().expectedClass() + ", got " + status);
            }
            if (!p.expectAccept() || status / 100 != 2) {
                rejected++;
                if (!p.expectAccept()) {
                    receiver.drain();
                }
                if (!before.equals(receiver.state().digest())) {
                    changedState.add(where);
                }
            }
        }
        // Counted over the deliveries that must be rejected and any other that got a 4xx.
        judge("I3", Checks.verdict(changedState, rejected, "rejected deliveries changed the state"));
        judge("I4", Checks.verdict(wrongClass, schedule.size(), "deliveries got the wrong response class"));
    }

    /** Judges I1, I2 and I6 on the state after the final drain, and returns its digest. */
    private String judgeEndState(OrderBook state) {
        List<Event> timeline = FaultSchedule.timeline(seed);
        List<String> want = ReferenceModel.expected(timeline).lines();
        List<String> got = state.lines();
        List<String> differences = new ArrayList<>();
        want.stream().filter(line -> !got.contains(line)).forEach(line -> differences.add("want " + line));
        int missing = differences.size();
        got.stream().filter(line -> !want.contains(line)).forEach(line -> differences.add("got " + line));
        // Out of every distinct line the two sides hold, so the count is at most the total (review, DECISIONS.md W).
        int distinct = want.size() + differences.size() - missing;
        judge("I1", Checks.verdict(differences, distinct, "order lines differ from the reference model"));

        List<String> orders = timeline.stream().map(Event::objectId).distinct().toList();
        List<String> wrongFulfilments = new ArrayList<>();
        for (String order : orders) {
            boolean paid = timeline.stream()
                    .anyMatch(e -> e.objectId().equals(order) && Event.ORDER_PAID.equals(e.type()));
            if (state.fulfilments(order) != (paid ? 1 : 0)) {
                wrongFulfilments.add(order + (paid ? " paid" : " unpaid") + " fulfilled " + state.fulfilments(order));
            }
        }
        judge("I2", Checks.verdict(wrongFulfilments, orders.size(), "orders have the wrong number of fulfilments"));

        List<Event> notes = timeline.stream().filter(e -> Event.ORDER_NOTE_ADDED.equals(e.type())).toList();
        List<String> missingNotes = new ArrayList<>();
        for (Event note : notes) {
            if (!state.hasNote(note.objectId(), note.noteId())) {
                missingNotes.add(note.noteId());
            }
        }
        judge("I6", Checks.verdict(missingNotes, notes.size(), "real notes are missing"));
        return state.digest();
    }

    /** I5: every delivery again, each at its own time, then a drain. The state must not change. */
    private void replayAll(Receiver receiver, String digest) {
        for (Planned p : schedule) {
            clock.set(p.sendAt());
            receiver.accept(p.delivery());
        }
        receiver.drain();
        boolean same = digest.equals(receiver.state().digest());
        String outcome = same ? "changed nothing" : "changed the state";
        String message = "replaying all " + schedule.size() + " deliveries " + outcome;
        judge("I5", new CheckResult(same ? Status.PASS : Status.FAIL, message));
    }

    /** Keeps the result of one invariant, with the seed put in front of its message. */
    private void judge(String id, CheckResult result) {
        results.put(id, new CheckResult(result.status(), "seed " + seed + ": " + result.message()));
    }
}
