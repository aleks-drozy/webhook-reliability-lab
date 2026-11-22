package lab.check;

import java.util.function.Function;
import java.util.function.Supplier;
import lab.idem.Idempotency;

/**
 * One idempotency check. The body gets a supplier of new, empty stores, so the same check can judge the lab's
 * store and any other store. The rule field holds the id of the rule in RULES.md (the same as the check id).
 */
public record IdemCheck(String id, String rule, Function<Supplier<Idempotency>, CheckResult> body) {
}
