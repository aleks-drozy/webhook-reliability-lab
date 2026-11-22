package lab.check;

import java.util.function.Function;

/**
 * One receiver check. The body gets a factory of new, empty receivers, so the same check can judge a correct
 * receiver and one broken on purpose. The rule field holds the id of the rule in RULES.md that the check tests:
 * for R1 to R13 it is the check's own id.
 */
public record Check(String id, String rule, Function<ReceiverFactory, CheckResult> body) {
}
