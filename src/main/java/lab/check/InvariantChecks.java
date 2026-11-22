package lab.check;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The invariant checks I1 to I6. Each runs the lab over a list of seeds and looks at its own invariant in every
 * run. It is FAIL as soon as a run breaks the invariant, with that run's message, which starts with the seed. It
 * is ERROR when no run broke it but one could not finish, and PASS otherwise.
 *
 * <p>An invariant tests several rules at once. Its rule field names the one it tests most directly, so that a
 * table of rules can list it there: I1 the final state (R7), I2 fulfilment (R8), I3 rejected deliveries (R9),
 * I4 the response classes, which are mostly signature checks (R1), I5 the replay (R4) and I6 the notes (R6).
 */
public final class InvariantChecks {

    /** The seeds the catalogue uses: a short, fixed list, so the whole catalogue runs in seconds. */
    public static final List<Long> SEEDS = List.of(0L, 1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L);

    private static final Map<String, String> RULE =
            Map.of("I1", "R7", "I2", "R8", "I3", "R9", "I4", "R1", "I5", "R4", "I6", "R6");

    private InvariantChecks() {
    }

    /**
     * I1 to I6 over these seeds. The six checks of one list share their runs: the first of them to judge a factory
     * runs the lab once per seed for it, and the others read those results. The factory is the key, by identity.
     * Before 2026-11-22 each check ran the seeds again (round 2, DECISIONS.md W8).
     */
    public static List<Check> all(List<Long> seeds) {
        List<Long> fixed = List.copyOf(seeds);
        Map<ReceiverFactory, List<RunResult>> runs = new IdentityHashMap<>();
        List<Check> checks = new ArrayList<>();
        for (String id : RunResult.INVARIANT_IDS) {
            checks.add(new Check(id, RULE.get(id), factory -> overSeeds(id, runs.computeIfAbsent(factory,
                    f -> fixed.stream().map(seed -> LabRun.run(seed, f)).toList()))));
        }
        return List.copyOf(checks);
    }

    private static CheckResult overSeeds(String id, List<RunResult> runs) {
        CheckResult firstError = null;
        for (RunResult run : runs) {
            CheckResult result = run.invariants().get(id);
            if (result.status() == Status.FAIL) {
                return result;
            }
            if (result.status() == Status.ERROR && firstError == null) {
                firstError = result;
            }
        }
        if (firstError != null) {
            return firstError;
        }
        return new CheckResult(Status.PASS, "no violation found in " + runs.size() + " seeded runs");
    }
}
