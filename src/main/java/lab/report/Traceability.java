package lab.report;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import lab.check.Check;
import lab.check.CheckCatalogue;
import lab.check.IdemChecks;
import lab.check.Rules;
import lab.planted.Planted;
import lab.planted.PlantedCatalogue;
import lab.planted.Register;
import lab.planted.ScoreRow;
import lab.planted.Scoreboard;

/**
 * The traceability table: for every rule, its doc page, the checks whose rule field names it, the planted items
 * that the rule's own check failed (the check with the rule's id), and the planted items that only the other
 * checks in the list failed. Those others are shared: an invariant or a vector check fails a receiver for any
 * fault it sees, not only one of this rule's, so they are kept apart (review of 2026-11-22, DECISIONS.md W5). A
 * rule whose own check failed no planted item says "teeth not measured".
 */
public final class Traceability {

    public static final String PATH = "evidence/traceability.csv";
    public static final String NOT_MEASURED = "teeth not measured";

    private Traceability() {
    }

    /** The trace command: the table for the registered planted receivers, written through Java as UTF-8. */
    public static void write(Path file) {
        HtmlReport.save(file, table(PlantedCatalogue.receivers()));
    }

    /** One CSV line per rule, R1 to R13 and then ID1 to ID7. No field holds a comma. */
    public static String table(List<Planted> planted) {
        List<Check> checks = CheckCatalogue.receiverChecks();
        List<ScoreRow> scores = Scoreboard.run(checks, planted, Register.load());
        StringBuilder csv = new StringBuilder("rule,doc_url,checks,caught_by_own_check,caught_only_by_shared_checks\n");
        for (Rules.Rule rule : Rules.all()) {
            List<String> ids = new ArrayList<>();
            checks.stream().filter(check -> check.rule().equals(rule.id())).forEach(check -> ids.add(check.id()));
            IdemChecks.all().stream().filter(check -> check.rule().equals(rule.id())).forEach(c -> ids.add(c.id()));
            List<String> own = caughtBy(scores, List.of(rule.id()));
            List<String> shared = caughtBy(scores, ids).stream().filter(id -> !own.contains(id)).toList();
            csv.append(rule.id() + "," + rule.docUrl() + "," + String.join(" ", ids) + ","
                    + (own.isEmpty() ? NOT_MEASURED : String.join(" ", own)) + ","
                    + (shared.isEmpty() ? "none" : String.join(" ", shared)) + "\n");
        }
        return csv.toString();
    }

    /** The planted items that at least one of these checks failed. */
    private static List<String> caughtBy(List<ScoreRow> scores, List<String> checkIds) {
        return scores.stream().filter(row -> row.killingChecks().stream().anyMatch(checkIds::contains))
                .map(ScoreRow::id).toList();
    }
}
