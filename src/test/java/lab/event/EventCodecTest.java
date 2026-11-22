package lab.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import lab.json.FlatJsonException;

class EventCodecTest {

    private static final String VALID =
            "{\"id\":\"evt_1\",\"type\":\"order.paid\",\"object_id\":\"ord_1\",\"note_id\":null,\"created\":5}";
    private static final Event VALID_EVENT = new Event("evt_1", Event.ORDER_PAID, "ord_1", null, 5L);

    /** Each row changes one part of VALID: the text to find and what replaces it. The result is still JSON. */
    private static final String[][] BROKEN_FIELDS = {
        {"\"id\":\"evt_1\",", ""},
        {"\"type\":\"order.paid\",", ""},
        {"\"object_id\":\"ord_1\",", ""},
        {"\"note_id\":null,", ""},
        {",\"created\":5", ""},
        {"\"id\":\"evt_1\"", "\"id\":7"},
        {"\"type\":\"order.paid\"", "\"type\":true"},
        {"\"object_id\":\"ord_1\"", "\"object_id\":null"},
        {"\"note_id\":null", "\"note_id\":3"},
        {"\"created\":5", "\"created\":\"5\""},
        // A note event with no note id is not a valid event in this lab.
        {"order.paid", "order.note_added"},
    };

    @Test
    void encodeWritesTheFiveKeysInTheFixedOrderWithANullNoteId() {
        assertEquals(VALID, new String(EventCodec.encode(VALID_EVENT), StandardCharsets.US_ASCII));
        assertEquals(VALID_EVENT, EventCodec.decode(utf8(VALID)));
    }

    @Test
    void anUnknownTypeAReSpacedBodyAndAnExtraKeyAllDecode() {
        assertEquals("order.refunded", EventCodec.decode(utf8(VALID.replace("order.paid", "order.refunded"))).type());
        assertEquals(VALID_EVENT, EventCodec.decode(utf8(VALID.replace(",", " ,\n ").replace(":", " : "))));
        assertEquals(VALID_EVENT, EventCodec.decode(utf8(VALID.replace("}", ",\"extra\":1}"))));
        // A note id on a type that is not a note is carried as it came. Only a note without one is refused.
        assertEquals("note_1", EventCodec.decode(utf8(VALID.replace("null", "\"note_1\""))).noteId());
    }

    @Test
    void aMissingOrWronglyTypedFieldIsRejected() {
        for (String[] row : BROKEN_FIELDS) {
            assertTrue(VALID.contains(row[0]), "row does not match VALID: " + row[0]);
            byte[] body = utf8(VALID.replace(row[0], row[1]));
            RuntimeException e = assertThrows(RuntimeException.class, () -> EventCodec.decode(body), row[0]);
            // Exactly this class: the body was read as JSON and then failed the field check.
            assertEquals(IllegalArgumentException.class, e.getClass(), row[0] + " -> " + row[1]);
        }
        assertThrows(FlatJsonException.class, () -> EventCodec.decode(utf8("[" + VALID + "]")));
    }

    /** The paid timeline holds all five event types, so its loop is also the round trip for every type. */
    @Test
    void bothTimelinesHaveTheExpectedEventsInOrderAndEveryEventRoundTrips() {
        List<Event> paid = Timeline.forOrder("ord_7", true);
        List<Event> unpaid = Timeline.forOrder("ord_8", false);
        assertEquals(List.of(Event.ORDER_CREATED, Event.ORDER_PAID, Event.ORDER_NOTE_ADDED, Event.ORDER_NOTE_ADDED,
                Event.ORDER_SHIPPED, Event.ORDER_DELIVERED), paid.stream().map(Event::type).toList());
        assertEquals(List.of(Event.ORDER_CREATED, Event.ORDER_NOTE_ADDED, Event.ORDER_NOTE_ADDED),
                unpaid.stream().map(Event::type).toList());
        Set<String> ids = new HashSet<>();
        for (Event event : paid) {
            assertEquals("ord_7", event.objectId());
            assertEquals(event.type().equals(Event.ORDER_NOTE_ADDED), event.noteId() != null, event.toString());
            assertEquals(event, EventCodec.decode(EventCodec.encode(event)));
            ids.add(event.id());
        }
        assertEquals(6, ids.size());
        assertNotEquals(paid.get(2).noteId(), paid.get(3).noteId());
        assertEquals(paid, Timeline.forOrder("ord_7", true));
        assertNotEquals(paid.get(0).id(), unpaid.get(0).id());
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
