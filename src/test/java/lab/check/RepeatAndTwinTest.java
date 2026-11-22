package lab.check;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import lab.event.Event;
import lab.receiver.AlternateReceiver;
import lab.receiver.ReferenceReceiver;

/** Rules R5 and R6 through the catalogue's own checks: a twin changes nothing, and two real notes both count. */
class RepeatAndTwinTest {

    private static final Check R5 = CheckCatalogue.receiverCheck("R5");
    private static final Check R6 = CheckCatalogue.receiverCheck("R6");
    private static final String RUNS = " of 2 runs got a 4xx or ended in the wrong state";

    @Test
    void bothCorrectReceiversApplyBothRealNotesAndIgnoreEveryTwin() {
        for (ReceiverFactory factory : List.<ReceiverFactory>of(ReferenceReceiver::new, AlternateReceiver::new)) {
            assertEquals(new CheckResult(Status.PASS, "0" + RUNS), Checks.run(R5, factory));
            assertEquals(new CheckResult(Status.PASS, "0" + RUNS), Checks.run(R6, factory));
        }
    }

    /**
     * Broken on purpose, for this test only. A (type, object id) key is right for the one-off types. Used on
     * every type, including the repeatable note type, it also drops the second real note, so R6 fails. A twin
     * is still ignored, so R5 passes.
     */
    @Test
    void theTypeAndObjectKeyUsedOnEveryTypeDropsTheSecondRealNote() {
        ReceiverFactory keyOnEveryType = config -> new ReferenceReceiver(config) {
            private final Set<String> keys = new HashSet<>();

            @Override
            protected boolean isDuplicate(Event event) {
                return !keys.add(event.type() + " " + event.objectId());
            }
        };
        assertEquals(Status.PASS, Checks.run(R5, keyOnEveryType).status());
        CheckResult result = Checks.run(R6, keyOnEveryType);
        String start = "2" + RUNS + ": created, note A, note B, drained at the end: "
                + "[state [ord_notes facts=[CREATED] notes=[note_ord_notes_a] fulfilments=0], want [";
        assertEquals(Status.FAIL, result.status());
        assertEquals(start, result.message().substring(0, start.length()));
    }

    /** Broken on purpose, for this test only: it keeps a note under its event id, so a twin adds a second note. */
    @Test
    void aNoteKeptUnderItsEventIdTurnsATwinIntoANewNote() {
        ReceiverFactory noteByEventId = config -> new ReferenceReceiver(config) {
            @Override
            protected void applyOne(Event e) {
                String noteId = e.noteId() == null ? null : e.id();
                super.applyOne(new Event(e.id(), e.type(), e.objectId(), noteId, e.created()));
            }
        };
        CheckResult result = Checks.run(R5, noteByEventId);
        assertEquals(Status.FAIL, result.status());
        assertTrue(result.message().contains("evt_ord_twin_note_a_twin"), result.message());
    }
}
