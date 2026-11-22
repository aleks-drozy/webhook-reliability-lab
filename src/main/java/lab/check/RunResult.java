package lab.check;

import java.util.List;
import java.util.Map;
import lab.sender.FaultKind;

/**
 * What one seeded run found: the seed, one result for each invariant I1 to I6 (keyed by id, in that order), and
 * for each fault kind the number of deliveries sent and the number that got the expected response class.
 */
public record RunResult(long seed, Map<String, CheckResult> invariants, Map<FaultKind, Integer> sent,
        Map<FaultKind, Integer> asExpected) {

    public static final List<String> INVARIANT_IDS = List.of("I1", "I2", "I3", "I4", "I5", "I6");

    /** True when all six invariants are PASS. */
    public boolean allPass() {
        return invariants.values().stream().allMatch(result -> result.status() == Status.PASS);
    }
}
