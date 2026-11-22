package lab.event;

/**
 * One synthetic event, written for this lab. The created field is carried and is not used for ordering.
 * Only order.note_added carries a note id. The record refuses a note event without one. It does not refuse
 * a note id on another type, because an event of a type this lab does not know may carry one.
 * Any type string outside the five below is still a valid event (an unknown type).
 */
public record Event(String id, String type, String objectId, String noteId, long created) {

    public static final String ORDER_CREATED = "order.created";
    public static final String ORDER_PAID = "order.paid";
    public static final String ORDER_NOTE_ADDED = "order.note_added";
    public static final String ORDER_SHIPPED = "order.shipped";
    public static final String ORDER_DELIVERED = "order.delivered";

    public Event {
        if (ORDER_NOTE_ADDED.equals(type) && noteId == null) {
            throw new IllegalArgumentException("order.note_added needs a note id");
        }
    }
}
