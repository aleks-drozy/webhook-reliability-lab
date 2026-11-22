package lab.receiver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import lab.event.Event;
import lab.event.Timeline;

class OrderBookTest {

    private static final List<Event> PAID_ORDER = Timeline.forOrder("ord_1", true);
    private static final List<Event> UNPAID_ORDER = Timeline.forOrder("ord_0", false);

    private static OrderBook bookOf(List<Event> events) {
        OrderBook book = new OrderBook();
        for (Event event : events) {
            book.apply(event);
        }
        return book;
    }

    private static Event note(String orderId, String noteId) {
        return new Event("evt_" + noteId, Event.ORDER_NOTE_ADDED, orderId, noteId, 1L);
    }

    /** The two digests were worked out with sha256sum over the expected lines, not with this repo's code. */
    @Test
    void twoTimelinesGiveOneSortedLinePerOrderAndTheSha256OfThoseLines() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", new OrderBook().digest());
        List<Event> events = new ArrayList<>(PAID_ORDER);
        events.addAll(UNPAID_ORDER);
        OrderBook book = bookOf(events);
        assertEquals(List.of("ord_0 facts=[CREATED] notes=[note_ord_0_a, note_ord_0_b] fulfilments=0",
                "ord_1 facts=[CREATED, PAID, SHIPPED, DELIVERED] notes=[note_ord_1_a, note_ord_1_b] fulfilments=1"),
                book.lines());
        assertEquals("362489487bf7cd5c4213725ab39c8030dfc1613f9aad96515fcf1ffe235e9ff4", book.digest());
        assertEquals(1, book.fulfilments("ord_1"));
        assertEquals(0, book.fulfilments("ord_0"));
        assertEquals(0, book.fulfilments("ord_never_seen"));
    }

    @Test
    void aRepeatATwinOrAnUnknownTypeChangesNothingAndAThirdRealNoteIsKept() {
        OrderBook book = bookOf(PAID_ORDER);
        String digest = book.digest();
        for (Event event : PAID_ORDER) {
            book.apply(event);
        }
        book.apply(new Event("evt_twin_with_a_new_id", Event.ORDER_PAID, "ord_1", null, 5L));
        book.apply(new Event("evt_refund", "order.refunded", "ord_1", null, 6L));
        book.apply(new Event("evt_other", "order.refunded", "ord_other", "note_x", 6L));
        assertEquals(digest, book.digest());
        assertEquals(1, book.lines().size());
        assertEquals(1, book.fulfilments("ord_1"));
        assertFalse(book.hasNote("ord_1", "note_ord_1_c") || book.hasNote("ord_other", "note_x"));
        book.apply(note("ord_1", "note_ord_1_c"));
        assertTrue(book.hasNote("ord_1", "note_ord_1_c") && book.hasNote("ord_1", "note_ord_1_a"));
        assertNotEquals(digest, book.digest());
        assertTrue(book.lines().get(0).contains("notes=[note_ord_1_a, note_ord_1_b, note_ord_1_c]"));
    }

    @Test
    void theDigestIsTheSameForAnyApplyOrderOfOneTimeline() {
        String expected = bookOf(PAID_ORDER).digest();
        Random random = new Random(7L);
        Set<List<Event>> ordersTried = new HashSet<>();
        for (int i = 0; i < 3000; i++) {
            List<Event> shuffled = new ArrayList<>(PAID_ORDER);
            Collections.shuffle(shuffled, random);
            ordersTried.add(shuffled);
            OrderBook book = bookOf(shuffled);
            assertEquals(expected, book.digest(), "apply order: " + shuffled);
            assertEquals(1, book.fulfilments("ord_1"), "apply order: " + shuffled);
        }
        assertTrue(ordersTried.size() >= 700, ordersTried.size() + " of the 720 orders were tried");
        assertNotEquals(expected, bookOf(Timeline.forOrder("ord_1", false)).digest());
    }

    /** Ids come from signed events, so they can hold any character. The lines must stay ASCII and unambiguous. */
    @Test
    void oddIdsAreWrittenAsAsciiAndDifferentStatesNeverShareALine() {
        assertEquals(List.of("ord%00201 facts=[] notes=[a%002cb] fulfilments=0"),
                bookOf(List.of(note("ord 1", "a,b"))).lines());
        assertEquals(List.of("ord%00201 facts=[] notes=[a, b] fulfilments=0"),
                bookOf(List.of(note("ord 1", "a"), note("ord 1", "b"))).lines());
        assertEquals(List.of("caf%00e9 facts=[] notes=[%] fulfilments=0"),
                bookOf(List.of(note("caf\u00e9", ""))).lines());
    }
}
