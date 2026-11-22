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
 * The traceability table: for every rule, its doc page, the checks whose rule field names it, and the planted
 * items those checks caught. A rule whose checks caught no planted item says "teeth not measured".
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
        StringBuilder csv = new StringBuilder("rule,doc_url,checks,planted_caught\n");
        for (Rules.Rule rule : Rules.all()) {
            List<String> ids = new ArrayList<>();
            checks.stream().filter(check -> check.rule().equals(rule.id())).forEach(check -> ids.add(check.id()));
            IdemChecks.all().stream().filter(check -> check.rule().equals(rule.id())).forEach(c -> ids.add(c.id()));
            List<String> caught = scores.stream().filter(row -> row.killingChecks().stream().anyMatch(ids::contains))
                    .map(ScoreRow::id).toList();
            csv.append(rule.id() + "," + rule.docUrl() + "," + String.join(" ", ids) + ","
                    + (caught.isEmpty() ? NOT_MEASURED : String.join(" ", caught)) + "\n");
        }
        return csv.toString();
    }
}
