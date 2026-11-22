package lab.check;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import lab.receiver.Decision;
import lab.receiver.Delivery;
import lab.receiver.Outcome;
import lab.receiver.ReferenceReceiver;

/** How a run of a catalogue check ends in PASS, FAIL or ERROR, judged with receivers broken on purpose here. */
class CheckRunnerTest {

    @Test
    void aFactoryThatThrowsGivesErrorAndNotFailForEveryReceiverCheck() {
        ReceiverFactory throwsAtOnce = config -> {
            throw new IllegalStateException("broken on purpose");
        };
        for (Check check : CheckCatalogue.receiverChecks()) {
            CheckResult result = Checks.run(check, throwsAtOnce);
            assertEquals(Status.ERROR, result.status(), check.id());
            assertTrue(result.message().contains("IllegalStateException: broken on purpose"), result.message());
        }
    }

    /** It answers 200 to everything and never changes its state. Only the checks it cannot break pass. */
    @Test
    void aStubThatAnswers2xxToEverythingFailsEveryCheckItCanBreak() {
        ReceiverFactory always2xx = config -> new ReferenceReceiver(config) {
            @Override
            public Decision accept(Delivery delivery) {
                return new Decision(200, Outcome.ACCEPTED, "stub");
            }
        };
        List<String> passing = new ArrayList<>();
        for (Check check : CheckCatalogue.receiverChecks()) {
            CheckResult result = Checks.run(check, always2xx);
            assertTrue(result.status() != Status.ERROR, check.id() + ": " + result);
            if (result.status() == Status.PASS) {
                passing.add(check.id());
            }
        }
        // These five want "no change" (a duplicate, a twin, an unknown type, a rejected delivery, a replay), and a
        // stub with a state that never changes gives exactly that.
        assertEquals(List.of("R4", "R5", "R11", "I3", "I5"), passing);
    }

    @Test
    void aSeededCheckThatFailsNamesTheSeedFirst() {
        ReceiverFactory neverDrains = config -> new ReferenceReceiver(config) {
            @Override
            public void drain() {
            }
        };
        CheckResult result = Checks.run(CheckCatalogue.receiverCheck("I1"), neverDrains);
        assertEquals(Status.FAIL, result.status());
        assertTrue(result.message().startsWith("seed " + InvariantChecks.SEEDS.get(0) + ": "), result.message());
    }

    /**
     * The checks send the same fixtures to every receiver they judge. A receiver that blanks the body it got must
     * not change what the next receiver gets: the reference receiver still passes R1 run after it. R1 sends
     * the same static body to both (review of 2026-11-22, DECISIONS.md W4).
     */
    @Test
    void aReceiverThatChangesTheBodyItGotCannotChangeTheNextResult() {
        ReceiverFactory blanksBodies = config -> new ReferenceReceiver(config) {
            @Override
            public Decision accept(Delivery delivery) {
                Arrays.fill(delivery.body(), (byte) ' ');
                return super.accept(delivery);
            }
        };
        Checks.run(CheckCatalogue.receiverCheck("R1"), blanksBodies);
        assertEquals(Status.PASS, Checks.run(CheckCatalogue.receiverCheck("R1"), ReferenceReceiver::new).status());
    }
}
