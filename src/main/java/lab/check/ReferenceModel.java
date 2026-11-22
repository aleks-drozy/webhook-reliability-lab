package lab.check;

import java.util.List;
import lab.event.Event;
import lab.receiver.OrderBook;

/**
 * The state a correct receiver should end with: every timeline event applied once, in timeline order. Whatever
 * order the deliveries arrive in, and whatever duplicates, twins and rejected deliveries come with them, the
 * receiver's final state must equal this one.
 */
public final class ReferenceModel {

    private ReferenceModel() {
    }

    public static OrderBook expected(List<Event> timeline) {
        OrderBook book = new OrderBook();
        for (Event event : timeline) {
            book.apply(event);
        }
        return book;
    }
}
