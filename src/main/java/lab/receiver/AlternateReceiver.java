package lab.receiver;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lab.event.Event;
import lab.event.EventCodec;
import lab.sig.Verdict;

/**
 * The second correct receiver, written on its own and built differently. It keeps no set of event ids, which
 * is the position of a receiver whose sender gives no stable event id. It relies on idempotent effects only:
 * it stores each effect once, so a repeated delivery lands on an effect that is already there.
 *
 * <p>It answers 204 for an acknowledged delivery, 401 when no signature matches or the timestamp is outside
 * the tolerance, and 400 for a missing or malformed header or body.
 */
public final class AlternateReceiver implements Receiver {

    /** What an event does: its type, the order and the note id. The event id and created are not part of it. */
    private record Effect(String type, String orderId, String noteId) {
    }

    private final ReceiverConfig config;
    private final String headerKey;
    private final List<Event> inbox = new ArrayList<>();
    /** For each effect, the first drained event that had it. */
    private final Map<Effect, Event> firstEventByEffect = new LinkedHashMap<>();

    public AlternateReceiver(ReceiverConfig config) {
        this.config = config;
        this.headerKey = config.scheme().headerName().toLowerCase(Locale.ROOT);
    }

    @Override
    public String name() {
        return "alternate";
    }

    @Override
    public Decision accept(Delivery delivery) {
        Verdict verdict = config.scheme().verify(delivery.body(), delivery.headers().get(headerKey),
                config.acceptedSecrets(), config.now().getAsLong(), config.toleranceSec());
        if (verdict == Verdict.MISSING_HEADER || verdict == Verdict.MALFORMED_HEADER) {
            return new Decision(400, Outcome.REJECTED, "no usable signature header: " + verdict);
        }
        if (verdict != Verdict.VALID) {
            return new Decision(401, Outcome.REJECTED, "not authenticated: " + verdict);
        }
        Event event;
        try {
            event = EventCodec.decode(delivery.body());
        } catch (IllegalArgumentException e) {
            return new Decision(400, Outcome.REJECTED, "the body is not a valid event");
        }
        if (!OrderBook.knows(event.type())) {
            return new Decision(204, Outcome.IGNORED_UNKNOWN_TYPE, "unknown event type, not queued");
        }
        inbox.add(event);
        return new Decision(204, Outcome.ACCEPTED, "queued");
    }

    @Override
    public void drain() {
        for (Event event : inbox) {
            firstEventByEffect.putIfAbsent(new Effect(event.type(), event.objectId(), event.noteId()), event);
        }
        inbox.clear();
    }

    /** A new book each time, built from the stored effects. */
    @Override
    public OrderBook state() {
        OrderBook book = new OrderBook();
        for (Event event : firstEventByEffect.values()) {
            book.apply(event);
        }
        return book;
    }
}
