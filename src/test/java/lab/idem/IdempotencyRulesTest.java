package lab.idem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import lab.check.CheckResult;
import lab.check.IdemCheck;
import lab.check.IdemChecks;
import lab.check.Status;

/** One named test per idempotency rule, each running its catalogue check against the lab's store. */
class IdempotencyRulesTest {

    private static final byte[] REQUEST = "amount=100".getBytes(StandardCharsets.US_ASCII);
    private static final StoredResponse OK = new StoredResponse(201, "created");

    private static CheckResult runCheck(String id, Supplier<Idempotency> stores) {
        IdemCheck check = IdemChecks.all().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
        return IdemChecks.run(check, stores);
    }

    private static void assertPasses(String id) {
        CheckResult result = runCheck(id, IdemChecks.referenceStore());
        assertEquals(Status.PASS, result.status(), id + ": " + result.message());
    }

    @Test
    void id1TheFirstCallRunsTheOperationAndSavesTheResult() {
        assertPasses("ID1");
    }

    @Test
    void id2TheSameRequestIsReplayedWithoutRunningAgain() {
        assertPasses("ID2");
    }

    @Test
    void id3ASaved500IsReplayed() {
        assertPasses("ID3");
    }

    @Test
    void id4ADifferentRequestWithTheSameKeyIsAnErrorAndDoesNotRun() {
        assertPasses("ID4");
    }

    @Test
    void id5ACallMadeWhileTheFirstIsRunningGetsAConflict() {
        assertPasses("ID5");
    }

    @Test
    void id6ARequestThatFailsValidationIsNotSaved() {
        assertPasses("ID6");
    }

    @Test
    void id7AKeyExpiresExactly24HoursAfterItWasSaved() {
        assertPasses("ID7");
    }

    /** A store with no memory runs every operation. Every check must notice it, by FAIL and not by ERROR. */
    @Test
    void aStoreWithNoMemoryFailsEveryCheck() {
        Supplier<Idempotency> forgetful = () -> (key, request, valid, operation) ->
                new IdemResult(IdemOutcome.EXECUTED, operation.get());
        for (IdemCheck check : IdemChecks.all()) {
            assertEquals(Status.FAIL, runCheck(check.id(), forgetful).status(), check.id());
        }
    }

    @Test
    void anOperationThatThrowsLeavesNothingSaved() {
        Idempotency store = IdemChecks.referenceStore().get();
        assertThrows(IllegalStateException.class, () -> store.execute("k", REQUEST, r -> true, () -> {
            throw new IllegalStateException("operation failed");
        }));
        assertEquals(new IdemResult(IdemOutcome.EXECUTED, OK), store.execute("k", REQUEST, r -> true, () -> OK));
        // An Error leaves nothing saved either, so the key is not blocked (review of 2026-11-22, DECISIONS.md W7).
        assertThrows(AssertionError.class,
                () -> store.execute("e", REQUEST, r -> true, () -> { throw new AssertionError(); }));
        assertEquals(new IdemResult(IdemOutcome.EXECUTED, OK), store.execute("e", REQUEST, r -> true, () -> OK));
    }

    /**
     * The ID5 check uses two threads and a latch (IdemChecks). A store that holds a lock for the whole call makes
     * the second caller wait instead of answering with a conflict. The check must give FAIL for it, after its
     * wait limit, and not hang. Found in the review of 2026-11-22 (DECISIONS.md W7).
     */
    @Test
    void id5AStoreThatMakesTheSecondCallerWaitFailsAndDoesNotHang() {
        Supplier<Idempotency> blocking = () -> {
            Idempotency inner = IdemChecks.referenceStore().get();
            return (key, request, valid, operation) -> {
                synchronized (inner) {
                    return inner.execute(key, request, valid, operation);
                }
            };
        };
        CheckResult result = runCheck("ID5", blocking);
        assertTrue(result.message().contains("no answer within 5 seconds") && result.status() == Status.FAIL);
    }
}
