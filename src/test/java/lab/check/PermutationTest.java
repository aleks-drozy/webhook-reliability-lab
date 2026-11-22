package lab.check;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import lab.event.Event;
import lab.receiver.AlternateReceiver;
import lab.receiver.ReferenceReceiver;

/** Rule R7 through the catalogue's own check: every arrival order of the six-event timeline. */
class PermutationTest {

    private static final Check R7 = CheckCatalogue.receiverCheck("R7");
    private static final String RESULT = " of 1440 runs got a 4xx or ended in the wrong state (720 arrival orders)";

    /** Each of the 720 orders is sent twice: drained at the end, and drained after each delivery. */
    @Test
    void bothCorrectReceiversReachTheReferenceStateInAll720ArrivalOrders() {
        for (ReceiverFactory factory : List.<ReceiverFactory>of(ReferenceReceiver::new, AlternateReceiver::new)) {
            assertEquals(new CheckResult(Status.PASS, "0" + RESULT), Checks.run(R7, factory));
        }
    }

    /**
     * Broken on purpose, for this test only: it drops an event that is applied before its order was created.
     * The created event comes first in 120 of the 720 orders, so the other 600 fail, both ways.
     */
    @Test
    void aReceiverThatDropsEventsBeforeTheCreatedEventFailsTheOther600Orders() {
        ReceiverFactory dropsEarlyEvents = config -> new ReferenceReceiver(config) {
            private final Set<String> createdOrders = new HashSet<>();

            @Override
            protected void applyOne(Event event) {
                if (Event.ORDER_CREATED.equals(event.type())) {
                    createdOrders.add(event.objectId());
                }
                if (createdOrders.contains(event.objectId())) {
                    super.applyOne(event);
                }
            }
        };
        CheckResult result = Checks.run(R7, dropsEarlyEvents);
        assertEquals(Status.FAIL, result.status());
        String start = "1200" + RESULT + ": arrival order [1, 0, 2, 3, 4, 5], drained at the end: [state [";
        assertEquals(start, result.message().substring(0, start.length()));
    }
}
