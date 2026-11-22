package lab.idem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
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
    }

    /**
     * ID5 with two real threads. The first thread's operation counts down "started" and then waits on "release",
     * so the test thread knows the operation is running when it makes the second call. No sleep is used: each
     * latch wait has a 10 second limit only so that a broken store fails the test instead of hanging it.
     */
    @Test
    void id5TwoThreadsTheSecondCallGetsAConflictAndTheOperationRunsOnce() throws InterruptedException {
        Idempotency store = IdemChecks.referenceStore().get();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger runs = new AtomicInteger();
        AtomicReference<IdemResult> first = new AtomicReference<>();
        Thread firstCaller = new Thread(() -> first.set(store.execute("k", REQUEST, r -> true, () -> {
            runs.incrementAndGet();
            started.countDown();
            await(release);
            return OK;
        })));
        firstCaller.start();
        IdemResult second;
        try {
            await(started);
            second = store.execute("k", REQUEST, r -> true, () -> {
                runs.incrementAndGet();
                return OK;
            });
        } finally {
            release.countDown();
        }
        firstCaller.join();
        assertEquals(new IdemResult(IdemOutcome.IN_PROGRESS_CONFLICT, null), second);
        assertEquals(new IdemResult(IdemOutcome.EXECUTED, OK), first.get());
        assertEquals(1, runs.get());
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS), "a latch was not counted down within 10 seconds");
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
