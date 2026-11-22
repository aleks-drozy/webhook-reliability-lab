package lab.check;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import java.util.stream.IntStream;
import lab.check.Checks.Setup;
import lab.event.Event;
import lab.event.Timeline;
import lab.receiver.OrderBook;
import lab.receiver.Receiver;

/**
 * The receiver rule checks about a series of deliveries: R4, R5, R6, R7, R8, R10 and R13. Most of them send the
 * series, signed, to two new receivers: one drains only at the end, the other after every delivery. Every answer
 * must be a 2xx, and the end state is judged against the reference model, or against what the same kind of
 * receiver holds without the extra deliveries. One object is made per check run, for the factory under test.
 */
final class StateChecks {

    private static final String RUNS_WRONG = "runs got a 4xx or ended in the wrong state";

    private final ReceiverFactory factory;
    private final Setup setup = Setup.load();

    private StateChecks(ReceiverFactory factory) {
        this.factory = factory;
    }

    /** A check whose body runs on a new StateChecks for the factory under test. Its rule is its id. */
    static Check check(String id, Function<StateChecks, CheckResult> body) {
        return new Check(id, id, factory -> body.apply(new StateChecks(factory)));
    }

    /** R4: one payment sent three times, before and after a drain, leaves what one delivery left. */
    CheckResult duplicates() {
        // The second event of a paid timeline is its payment.
        Event payment = Timeline.forOrder("ord_dup", true).get(1);
        List<String> once = linesAfter(List.of(payment));
        return runs(sendAll("one payment sent three times", List.of(payment, payment, payment), wants(once)), 2);
    }

    /** R5: each event of a paid order followed by its twin ends as the events alone did. Each note has a twin. */
    CheckResult twins() {
        List<Event> timeline = Timeline.forOrder("ord_twin", true);
        List<Event> withTwins = new ArrayList<>();
        for (Event event : timeline) {
            withTwins.add(event);
            withTwins.add(twin(event));
        }
        return runs(sendAll("each event followed by its twin", withTwins, wants(linesAfter(timeline))), 2);
    }

    /** R6: created, note A and note B. The two notes are real events of the repeatable type: both are applied. */
    CheckResult realRepeats() {
        List<Event> timeline = Timeline.forOrder("ord_notes", false);
        return runs(sendAll("created, note A, note B", timeline, wants(model(timeline))), 2);
    }

    /** R7: all 720 arrival orders of the six-event timeline end in the reference state, one fulfilment included. */
    CheckResult everyArrivalOrder() {
        List<Event> timeline = Timeline.forOrder("ord_order", true);
        Function<OrderBook, String> reference = wants(model(timeline));
        List<List<Integer>> orders = permutations(IntStream.range(0, timeline.size()).boxed().toList());
        List<String> problems = new ArrayList<>();
        for (List<Integer> order : orders) {
            List<Event> arrival = order.stream().map(timeline::get).toList();
            problems.addAll(sendAll("arrival order " + order, arrival, reference));
        }
        return Checks.verdict(problems, 2 * orders.size(), RUNS_WRONG + " (" + orders.size() + " arrival orders)");
    }

    /** R8: a paid and an unpaid order, with the payment sent again and as a twin: fulfilled once, and never. */
    CheckResult fulfilment() {
        List<Event> events = new ArrayList<>(Timeline.forOrder("ord_paid", true));
        events.addAll(Timeline.forOrder("ord_unpaid", false));
        // The second event of a paid timeline is its payment.
        Event payment = events.get(1);
        events.add(payment);
        events.add(twin(payment));
        Function<OrderBook, String> onceAndNever = state -> {
            int paid = state.fulfilments("ord_paid");
            int unpaid = state.fulfilments("ord_unpaid");
            return paid == 1 && unpaid == 0 ? null : "fulfilled " + paid + " time(s) paid and " + unpaid + " unpaid";
        };
        return runs(sendAll("a paid and an unpaid order, the payment again and its twin", events, onceAndNever), 2);
    }

    /** R10: a whole timeline is acknowledged and nothing shows until the drain, which then applies all of it. */
    CheckResult acknowledgeFirst() {
        List<Event> timeline = Timeline.forOrder("ord_later", true);
        Receiver receiver = setup.receiver(factory);
        int acknowledged = 0;
        for (Event event : timeline) {
            acknowledged += receiver.accept(setup.signed(event)).status() / 100 == 2 ? 1 : 0;
        }
        List<String> before = receiver.state().lines();
        receiver.drain();
        List<String> after = receiver.state().lines();
        boolean ok = acknowledged == timeline.size() && before.isEmpty() && after.equals(model(timeline));
        return new CheckResult(ok ? Status.PASS : Status.FAIL, acknowledged + " of " + timeline.size()
                + " acknowledged, state before the drain " + before + ", after it " + after);
    }

    /** R13: created is not a key. The six events with one created value, then with the values shuffled by seed. */
    CheckResult createdIsNotAKey() {
        List<Event> timeline = Timeline.forOrder("ord_created", true);
        Function<OrderBook, String> reference = wants(model(timeline));
        List<Long> sameValue = Collections.nCopies(timeline.size(), Checks.NOW);
        List<String> problems = sendAll("one created value for all six", withCreated(timeline, sameValue), reference);
        for (long seed : InvariantChecks.SEEDS) {
            List<Long> shuffled = new ArrayList<>(timeline.stream().map(Event::created).toList());
            Collections.shuffle(shuffled, new Random(seed));
            problems.addAll(sendAll("seed " + seed + ": created shuffled", withCreated(timeline, shuffled), reference));
        }
        return runs(problems, 2 + 2 * InvariantChecks.SEEDS.size());
    }

    /**
     * Sends the events, signed, in order to two new receivers: the first drains once at the end, the second after
     * every delivery. Every answer must be a 2xx. The judge looks at each end state and says what is wrong with
     * it, or gives null. Returns at most one problem per receiver, starting with the label.
     */
    private List<String> sendAll(String label, List<Event> events, Function<OrderBook, String> judge) {
        List<String> problems = new ArrayList<>();
        for (boolean drainEach : List.of(false, true)) {
            Receiver receiver = setup.receiver(factory);
            List<String> wrong = new ArrayList<>();
            for (int i = 0; i < events.size(); i++) {
                int status = receiver.accept(setup.signed(events.get(i))).status();
                if (status / 100 != 2) {
                    wrong.add("delivery " + i + " got " + status / 100 + "xx");
                }
                if (drainEach) {
                    receiver.drain();
                }
            }
            receiver.drain();
            String state = judge.apply(receiver.state());
            if (state != null) {
                wrong.add(state);
            }
            if (!wrong.isEmpty()) {
                problems.add(label + (drainEach ? ", drained after each: " : ", drained at the end: ") + wrong);
            }
        }
        return problems;
    }

    /** The order lines after sending the events, signed, to a new receiver and draining once. */
    private List<String> linesAfter(List<Event> events) {
        Receiver receiver = setup.receiver(factory);
        events.forEach(event -> receiver.accept(setup.signed(event)));
        receiver.drain();
        return receiver.state().lines();
    }

    private static CheckResult runs(List<String> problems, int total) {
        return Checks.verdict(problems, total, RUNS_WRONG);
    }

    private static List<String> model(List<Event> events) {
        return ReferenceModel.expected(events).lines();
    }

    /** A judge that wants exactly these order lines. */
    private static Function<OrderBook, String> wants(List<String> lines) {
        return state -> lines.equals(state.lines()) ? null : "state " + state.lines() + ", want " + lines;
    }

    /** A new id with the same type, order, note id and created: the same change, sent as another event. */
    private static Event twin(Event event) {
        return new Event(event.id() + "_twin", event.type(), event.objectId(), event.noteId(), event.created());
    }

    /** The same events with these created values, one per event. */
    private static List<Event> withCreated(List<Event> events, List<Long> created) {
        List<Event> changed = new ArrayList<>();
        for (int i = 0; i < events.size(); i++) {
            Event e = events.get(i);
            changed.add(new Event(e.id(), e.type(), e.objectId(), e.noteId(), created.get(i)));
        }
        return changed;
    }

    /** Every order of the items, n! lists: each item is put first in turn and the rest are ordered the same way. */
    private static <T> List<List<T>> permutations(List<T> items) {
        if (items.isEmpty()) {
            return List.of(List.of());
        }
        List<List<T>> all = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            List<T> rest = new ArrayList<>(items);
            T first = rest.remove(i);
            for (List<T> tail : permutations(rest)) {
                List<T> order = new ArrayList<>(List.of(first));
                order.addAll(tail);
                all.add(order);
            }
        }
        return all;
    }
}
