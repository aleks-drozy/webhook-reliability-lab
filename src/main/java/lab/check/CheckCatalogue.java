package lab.check;

import java.util.ArrayList;
import java.util.List;

/**
 * Every check the lab has, in one place. The demo, the scoreboard and the JUnit tests all run these lists, so
 * each check is written once.
 */
public final class CheckCatalogue {

    private CheckCatalogue() {
    }

    /** R1 to R13, then I1 to I6 over {@link InvariantChecks#SEEDS}, then VEC-HEX and VEC-B64. */
    public static List<Check> receiverChecks() {
        return receiverChecks(InvariantChecks.SEEDS);
    }

    /** The same checks with I1 to I6 run over other seeds, for a caller that picks its own number of seeds. */
    public static List<Check> receiverChecks(List<Long> seeds) {
        List<Check> checks = new ArrayList<>(RuleChecks.all());
        checks.addAll(InvariantChecks.all(seeds));
        checks.addAll(VectorChecks.all());
        return List.copyOf(checks);
    }

    /** The receiver check with this id. Throws IllegalArgumentException for an id that is not in the list. */
    public static Check receiverCheck(String id) {
        return receiverChecks().stream().filter(check -> check.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unknown check: " + id));
    }

    /** ID1 to ID7. A store under test must read its time from {@link IdemChecks#CLOCK}. */
    public static List<IdemCheck> idempotencyChecks() {
        return IdemChecks.all();
    }
}
