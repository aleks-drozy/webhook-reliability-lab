package lab.receiver;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lab.event.Event;
import lab.event.EventCodec;
import lab.sig.Verdict;

/**
 * The first correct receiver. It remembers the id of every event it has acknowledged, so a second delivery of
 * the same event is acknowledged again and changes nothing. It answers 200 or 400.
 *
 * <p>The class is not final and every step is a small protected method (verify, parse, isDuplicate, record,
 * applyOne), so a class written later can replace exactly one step and keep the rest.
 */
public class ReferenceReceiver implements Receiver {

    private final ReceiverConfig config;
    private final Set<String> seenEventIds = new HashSet<>();
    private final List<Event> inbox = new ArrayList<>();
    private final OrderBook book = new OrderBook();

    public ReferenceReceiver(ReceiverConfig config) {
        this.config = config;
    }

    @Override
    public String name() {
        return "reference";
    }

    /** The order matters: the signature is checked on the raw bytes before any of the body is parsed. */
    @Override
    public Decision accept(Delivery delivery) {
        Verdict verdict = verify(delivery);
        if (verdict != Verdict.VALID) {
            return new Decision(400, Outcome.REJECTED, "signature check: " + verdict);
        }
        Event event;
        try {
            event = parse(delivery.body());
        } catch (IllegalArgumentException e) {
            return new Decision(400, Outcome.REJECTED, "body: " + e.getMessage());
        }
        if (isDuplicate(event)) {
            return new Decision(200, Outcome.DUPLICATE_NOOP, "event id already seen");
        }
        record(event);
        if (!OrderBook.knows(event.type())) {
            return new Decision(200, Outcome.IGNORED_UNKNOWN_TYPE, "unknown event type");
        }
        return new Decision(200, Outcome.ACCEPTED, "queued");
    }

    @Override
    public void drain() {
        for (Event event : inbox) {
            applyOne(event);
        }
        inbox.clear();
    }

    /** The book itself, not a copy. It changes only in drain. */
    @Override
    public OrderBook state() {
        return book;
    }

    protected ReceiverConfig config() {
        return config;
    }

    /** Step 1. Judges the signature header against the body bytes exactly as they arrived. */
    protected Verdict verify(Delivery delivery) {
        String header = delivery.headers().get(config.scheme().headerName().toLowerCase(Locale.ROOT));
        return config.scheme().verify(delivery.body(), header, config.acceptedSecrets(), config.now().getAsLong(),
                config.toleranceSec());
    }

    /** Step 2. Reads the event. Throws IllegalArgumentException for a body that is not a valid event. */
    protected Event parse(byte[] body) {
        return EventCodec.decode(body);
    }

    /** Step 3. True when this event id was acknowledged before, drained or not. */
    protected boolean isDuplicate(Event event) {
        return seenEventIds.contains(event.id());
    }

    /** Step 4. Remembers the event id and queues the event. Nothing is applied yet. */
    protected void record(Event event) {
        seenEventIds.add(event.id());
        inbox.add(event);
    }

    /** Step 5. Applies one queued event. An event of an unknown type changes nothing. */
    protected void applyOne(Event event) {
        book.apply(event);
    }
}
