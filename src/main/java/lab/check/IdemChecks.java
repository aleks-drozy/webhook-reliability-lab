package lab.check;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lab.idem.IdemOutcome;
import lab.idem.IdemResult;
import lab.idem.Idempotency;
import lab.idem.IdempotencyStore;
import lab.idem.StoredResponse;

/**
 * The seven idempotency checks, ID1 to ID7, one per rule in RULES.md. Each check asks the supplier for a new
 * store, makes a few calls and judges the outcomes, the responses and how often the operation ran.
 *
 * <p>The body of a check only gets a supplier of stores, so the store and the check must share one clock for
 * ID7 to move time. That clock is {@link #CLOCK}: every check sets it at its start, and a store under test must
 * read its time from it. The checks therefore run one at a time.
 */
public final class IdemChecks {

    /** Keys expire 24 hours after they were saved. */
    public static final long TTL_SEC = 24L * 60 * 60;
    /** The injected clock in epoch seconds, shared by the checks and the stores they judge. */
    public static final AtomicLong CLOCK = new AtomicLong();

    private static final long START = 1_800_000_000L;
    private static final String KEY = "key-0001";
    private static final byte[] REQUEST = "amount=100&order=ord_1".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] OTHER_REQUEST = "amount=999&order=ord_1".getBytes(StandardCharsets.US_ASCII);
    private static final Predicate<byte[]> VALID = request -> true;
    private static final StoredResponse CREATED = new StoredResponse(201, "created");
    private static final StoredResponse SERVER_ERROR = new StoredResponse(500, "server error");

    private IdemChecks() {
    }

    /** New stores of the lab's own kind, on the shared clock. */
    public static Supplier<Idempotency> referenceStore() {
        return () -> new IdempotencyStore(CLOCK::get, TTL_SEC);
    }

    public static List<IdemCheck> all() {
        return List.of(
                new IdemCheck("ID1", "ID1", IdemChecks::firstCallRunsAndSaves),
                new IdemCheck("ID2", "ID2", IdemChecks::sameRequestIsReplayed),
                new IdemCheck("ID3", "ID3", IdemChecks::savedServerErrorIsReplayed),
                new IdemCheck("ID4", "ID4", IdemChecks::differentRequestIsAnError),
                new IdemCheck("ID5", "ID5", IdemChecks::callWhileRunningIsAConflict),
                new IdemCheck("ID6", "ID6", IdemChecks::failedValidationIsNotSaved),
                new IdemCheck("ID7", "ID7", IdemChecks::keyExpiresAfter24Hours));
    }

    /** Runs one check. An exception from the store under test gives ERROR, not FAIL. */
    public static CheckResult run(IdemCheck check, Supplier<Idempotency> stores) {
        try {
            return check.body().apply(stores);
        } catch (RuntimeException e) {
            return new CheckResult(Status.ERROR, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** The idempotency command: one line per check against the lab's store. Returns 1 if any is not PASS. */
    public static int print(PrintStream out) {
        int code = 0;
        for (IdemCheck check : all()) {
            CheckResult result = run(check, referenceStore());
            out.println(String.format(Locale.ROOT, "%-4s %-5s %s  %s", check.id(), result.status(),
                    Rules.byId(check.rule()).docUrl(), result.message()));
            if (result.status() != Status.PASS) {
                code = 1;
            }
        }
        return code;
    }

    private static CheckResult firstCallRunsAndSaves(Supplier<Idempotency> stores) {
        Idempotency store = newStore(stores);
        AtomicInteger runs = new AtomicInteger();
        IdemResult first = store.execute(KEY, REQUEST, VALID, counted(runs, CREATED));
        // A second run would give a 500, so a 201 here can only be the saved response.
        IdemResult again = store.execute(KEY, REQUEST, VALID, counted(runs, SERVER_ERROR));
        boolean ok = new IdemResult(IdemOutcome.EXECUTED, CREATED).equals(first) && CREATED.equals(again.response());
        return verdict(ok, "first call " + describe(first) + ", same call again " + describe(again));
    }

    private static CheckResult sameRequestIsReplayed(Supplier<Idempotency> stores) {
        Idempotency store = newStore(stores);
        AtomicInteger runs = new AtomicInteger();
        store.execute(KEY, REQUEST, VALID, counted(runs, CREATED));
        IdemResult again = store.execute(KEY, REQUEST, VALID, counted(runs, CREATED));
        boolean ok = new IdemResult(IdemOutcome.REPLAYED, CREATED).equals(again) && runs.get() == 1;
        return verdict(ok, "same call again " + describe(again) + ", " + ran(runs));
    }

    private static CheckResult savedServerErrorIsReplayed(Supplier<Idempotency> stores) {
        Idempotency store = newStore(stores);
        AtomicInteger runs = new AtomicInteger();
        store.execute(KEY, REQUEST, VALID, counted(runs, SERVER_ERROR));
        IdemResult again = store.execute(KEY, REQUEST, VALID, counted(runs, CREATED));
        boolean ok = new IdemResult(IdemOutcome.REPLAYED, SERVER_ERROR).equals(again) && runs.get() == 1;
        return verdict(ok, "first call saved a 500, same call again " + describe(again) + ", " + ran(runs));
    }

    private static CheckResult differentRequestIsAnError(Supplier<Idempotency> stores) {
        Idempotency store = newStore(stores);
        AtomicInteger runs = new AtomicInteger();
        store.execute(KEY, REQUEST, VALID, counted(runs, CREATED));
        IdemResult other = store.execute(KEY, OTHER_REQUEST, VALID, counted(runs, CREATED));
        boolean ok = other.outcome() == IdemOutcome.MISMATCH_ERROR && runs.get() == 1;
        return verdict(ok, "same key, different request " + describe(other) + ", " + ran(runs));
    }

    /** The operation itself makes the second call, so the first call is still running. No thread is needed. */
    private static CheckResult callWhileRunningIsAConflict(Supplier<Idempotency> stores) {
        Idempotency store = newStore(stores);
        AtomicInteger runs = new AtomicInteger();
        AtomicReference<IdemResult> inner = new AtomicReference<>();
        IdemResult outer = store.execute(KEY, REQUEST, VALID, () -> {
            runs.incrementAndGet();
            inner.set(store.execute(KEY, REQUEST, VALID, counted(runs, CREATED)));
            return CREATED;
        });
        boolean ok = inner.get().outcome() == IdemOutcome.IN_PROGRESS_CONFLICT
                && outer.outcome() == IdemOutcome.EXECUTED && runs.get() == 1;
        return verdict(ok, "call made while the first ran " + describe(inner.get()) + ", " + ran(runs));
    }

    private static CheckResult failedValidationIsNotSaved(Supplier<Idempotency> stores) {
        Idempotency store = newStore(stores);
        AtomicInteger runs = new AtomicInteger();
        IdemResult rejected = store.execute(KEY, REQUEST, request -> false, counted(runs, SERVER_ERROR));
        IdemResult later = store.execute(KEY, REQUEST, VALID, counted(runs, CREATED));
        boolean ok = rejected.outcome() == IdemOutcome.VALIDATION_NOT_SAVED
                && later.outcome() == IdemOutcome.EXECUTED && CREATED.equals(later.response()) && runs.get() == 1;
        return verdict(ok, "invalid request " + describe(rejected) + ", later call " + describe(later));
    }

    private static CheckResult keyExpiresAfter24Hours(Supplier<Idempotency> stores) {
        Idempotency store = newStore(stores);
        AtomicInteger runs = new AtomicInteger();
        store.execute(KEY, REQUEST, VALID, counted(runs, CREATED));
        CLOCK.set(START + TTL_SEC - 1);
        IdemResult before = store.execute(KEY, REQUEST, VALID, counted(runs, CREATED));
        CLOCK.set(START + TTL_SEC);
        IdemResult at = store.execute(KEY, REQUEST, VALID, counted(runs, CREATED));
        boolean ok = before.outcome() == IdemOutcome.REPLAYED && at.outcome() == IdemOutcome.EXECUTED
                && runs.get() == 2;
        return verdict(ok, "1 second before 24 hours " + describe(before) + ", at 24 hours " + describe(at));
    }

    /** Sets the clock to the start time and asks for a new store. */
    private static Idempotency newStore(Supplier<Idempotency> stores) {
        CLOCK.set(START);
        return stores.get();
    }

    /** An operation that counts its runs and gives the response. */
    private static Supplier<StoredResponse> counted(AtomicInteger runs, StoredResponse response) {
        return () -> {
            runs.incrementAndGet();
            return response;
        };
    }

    private static CheckResult verdict(boolean ok, String message) {
        return new CheckResult(ok ? Status.PASS : Status.FAIL, message);
    }

    private static String describe(IdemResult result) {
        StoredResponse response = result.response();
        return response == null ? result.outcome().toString() : result.outcome() + " " + response.status();
    }

    private static String ran(AtomicInteger runs) {
        return "operation ran " + runs.get() + " time(s)";
    }
}
