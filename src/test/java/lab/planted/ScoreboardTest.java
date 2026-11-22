package lab.planted;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import lab.check.Check;
import lab.check.CheckCatalogue;
import lab.check.CheckResult;
import lab.check.Status;
import lab.receiver.ReferenceReceiver;

/** The scoring rule, judged with stub checks, and the scoreboard command on the real catalogue. */
class ScoreboardTest {

    /** The latest scoreboard round committed under evidence (DECISIONS.md V2 and W5). */
    private static final String LATEST_ROUND = Scoreboard.ROUNDS.get(Scoreboard.ROUNDS.size() - 1);

    /** Scores one item, p1, against stub checks C0, C1, ... that return these statuses in turn. */
    private static ScoreRow score(Register register, Status... results) {
        List<Check> checks = new ArrayList<>();
        for (int i = 0; i < results.length; i++) {
            Status result = results[i];
            checks.add(new Check("C" + i, "R1", factory -> new CheckResult(result, "stub")));
        }
        Planted item = new Planted("p1", "stub", "same-folder", ReferenceReceiver::new);
        return Scoreboard.run(checks, List.of(item), register).get(0);
    }

    @Test
    void eachStatusFollowsTheScoringRuleAndTheRegister(@TempDir Path dir) throws IOException {
        Register empty = new Register(List.of(), Map.of(), Map.of());
        assertEquals("CAUGHT", score(empty, Status.PASS, Status.FAIL, Status.ERROR).status());
        assertEquals("DID_NOT_RUN", score(empty, Status.PASS, Status.ERROR).status());
        assertEquals("SURVIVED", score(empty, Status.PASS, Status.PASS).status());
        Files.writeString(dir.resolve("r.csv"), "id,description,authoring,equivalent_reason\np1,d,same-folder,why\n");
        Files.writeString(dir.resolve("p.csv"), "id,predicted,predicted_checks\np1,CAUGHT,C1 C3\n");
        Register reasoned = Register.load(dir.resolve("r.csv"), dir.resolve("p.csv"));
        assertEquals("EQUIVALENT", score(reasoned, Status.PASS, Status.PASS).status());
        // A reason in the register never hides a FAIL or an ERROR.
        assertEquals(new ScoreRow("p1", "CAUGHT", List.of("C1", "C3"), "CAUGHT C1 C3"),
                score(reasoned, Status.PASS, Status.FAIL, Status.ERROR, Status.FAIL));
        assertEquals("DID_NOT_RUN", score(reasoned, Status.ERROR).status());
    }

    /**
     * Criterion 15. The command on the real catalogue prints, below its first line, exactly what the latest evidence
     * file holds: the count, every planted item's status, killing checks and prediction, and the false alarms. When a
     * check or a planted receiver changes, a new round is recorded and LATEST_ROUND names it.
     */
    @Test
    void theCommandPrintsWhatTheLatestEvidenceFileHoldsAndWritesWhatItPrints(@TempDir Path dir) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Path file = dir.resolve("evidence/round0.txt");
        Map<String, String> options = Map.of("--round", "0", "--frozen-at", "abc1234", "--write", file.toString());
        assertEquals(0, Scoreboard.command(options, new PrintStream(bytes, true, StandardCharsets.UTF_8)));
        String printed = bytes.toString(StandardCharsets.UTF_8);
        int checks = CheckCatalogue.receiverChecks().size();
        assertEquals("scoreboard round 0, checks frozen at abc1234, " + checks + " checks",
                printed.lines().findFirst().get());
        String latest = Files.readString(Path.of(LATEST_ROUND), StandardCharsets.UTF_8);
        assertEquals(latest.lines().skip(1).toList(), printed.lines().skip(1).toList());
        assertEquals(printed, Files.readString(file, StandardCharsets.UTF_8));
    }
}
