package lab.planted;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lab.check.Check;
import lab.check.CheckCatalogue;
import lab.check.Checks;
import lab.check.Status;

/** Runs every check against each receiver and scores it by the rule of spec section 6. */
public final class Scoreboard {

    /** The rounds recorded so far, oldest first. The scoreboard must print what the last one holds (criterion 15). */
    public static final List<String> ROUNDS = List.of("evidence/round1.txt", "evidence/round2.txt");

    private Scoreboard() {
    }

    /**
     * CAUGHT when at least one check is FAIL, DID_NOT_RUN when none fails and at least one is ERROR, SURVIVED
     * otherwise. A survivor with a reason in the register is EQUIVALENT, so a reason never hides a FAIL or an ERROR.
     */
    public static List<ScoreRow> run(List<Check> checks, List<Planted> planted, Register register) {
        List<ScoreRow> rows = new ArrayList<>();
        for (Planted item : planted) {
            List<String> failed = new ArrayList<>();
            boolean error = false;
            for (Check check : checks) {
                Status status = Checks.run(check, item.factory()).status();
                if (status == Status.FAIL) {
                    failed.add(check.id());
                }
                error = error || status == Status.ERROR;
            }
            String status = !failed.isEmpty() ? "CAUGHT" : error ? "DID_NOT_RUN"
                    : register.equivalentReasons().containsKey(item.id()) ? "EQUIVALENT" : "SURVIVED";
            rows.add(new ScoreRow(item.id(), status, failed, register.predictions().getOrDefault(item.id(), "none")));
        }
        return rows;
    }

    /**
     * The scoreboard command, with the options --round, --frozen-at and --write (a file, written as UTF-8). It
     * exits 1 when a correct receiver is not SURVIVED, that is when it has a false alarm or a check that errs.
     */
    public static int command(Map<String, String> options, PrintStream out) {
        List<Check> checks = CheckCatalogue.receiverChecks();
        Register register = Register.load();
        StringBuilder text = new StringBuilder("scoreboard round " + options.getOrDefault("--round", "not given")
                + ", checks frozen at " + options.getOrDefault("--frozen-at", "not given") + ", " + checks.size()
                + " checks\n" + register.ids().size() + " planted items are registered\n");
        for (ScoreRow row : run(checks, PlantedCatalogue.receivers(), register)) {
            String killedBy = row.killingChecks().isEmpty() ? "none" : String.join(" ", row.killingChecks());
            text.append(String.format(Locale.ROOT, "%-28s %-11s killed by %s, predicted %s\n", row.id(),
                    row.status(), killedBy, row.predicted()));
        }
        List<ScoreRow> correct = run(checks, PlantedCatalogue.correctReceivers(), register);
        for (ScoreRow row : correct) {
            text.append("correct receiver " + row.id() + ": " + row.killingChecks().size() + " false alarms (status "
                    + row.status() + ")\n");
        }
        out.print(text);
        if (options.containsKey("--write")) {
            Path file = Path.of(options.get("--write"));
            try {
                Files.createDirectories(file.toAbsolutePath().getParent());
                Files.writeString(file, text, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return correct.stream().allMatch(row -> row.status().equals("SURVIVED")) ? 0 : 1;
    }
}
