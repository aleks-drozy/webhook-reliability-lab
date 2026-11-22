package lab.event;

import java.util.ArrayList;
import java.util.List;

/**
 * The reference timeline of one order: created, paid, note A, note B, shipped, delivered.
 * An unpaid order has only created, note A and note B.
 */
public final class Timeline {

    /** A made-up start value for the created field, in epoch seconds. Each later event adds one minute. */
    static final long FIRST_CREATED = 1_800_000_000L;

    private Timeline() {
    }

    /** Event ids and note ids are built from the order id, so two calls give equal lists. */
    public static List<Event> forOrder(String orderId, boolean paid) {
        List<Event> events = new ArrayList<>();
        add(events, orderId, "created", Event.ORDER_CREATED, null);
        if (paid) {
            add(events, orderId, "paid", Event.ORDER_PAID, null);
        }
        add(events, orderId, "note_a", Event.ORDER_NOTE_ADDED, "note_" + orderId + "_a");
        add(events, orderId, "note_b", Event.ORDER_NOTE_ADDED, "note_" + orderId + "_b");
        if (paid) {
            add(events, orderId, "shipped", Event.ORDER_SHIPPED, null);
            add(events, orderId, "delivered", Event.ORDER_DELIVERED, null);
        }
        return List.copyOf(events);
    }

    private static void add(List<Event> events, String orderId, String step, String type, String noteId) {
        String id = "evt_" + orderId + "_" + step;
        long created = FIRST_CREATED + 60L * events.size();
        events.add(new Event(id, type, orderId, noteId, created));
    }
}
