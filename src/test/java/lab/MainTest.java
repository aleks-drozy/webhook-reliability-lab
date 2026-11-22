package lab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import lab.check.ReceiverFactory;
import lab.planted.Planted;
import lab.planted.PlantedCatalogue;
import lab.receiver.ReferenceReceiver;
import lab.report.ConsoleReport;
import lab.report.Counts;
import lab.sender.FaultKind;
import lab.sig.Schemes;

class MainTest {

    /** Runs Main and returns "exit code: printed text", with the text stripped. */
    private static String run(String... args) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int code = Main.run(args, new PrintStream(bytes, true, StandardCharsets.UTF_8));
        return code + ": " + bytes.toString(StandardCharsets.UTF_8).strip();
    }

    /** The lines of the fault matrix that start with this kind's label. */
    private static List<String> rows(String printed, FaultKind kind) {
        return printed.lines().filter(line -> line.startsWith(kind.label() + " ")).toList();
    }

    /** Replaces the skeleton's one-line demo test (DECISIONS.md, module 8). */
    @Test
    void theDemoPrintsTheSevenPartsInOrderAndEndsWithThePathOfTheReport() {
        String printed = run("demo", "--seeds", "3");
        List<String> parts = List.of("0: Webhook Reliability Lab\n", "nothing leaves this machine", "seeds 0 to 2 (3 ",
                "scheme timestamped-hex", "Fault matrix", "Invariants I1 to I6", "Receivers broken on purpose",
                "Idempotency rules: 7 of 7 hold", "Loopback HTTP run", "\nreport/index.html");
        int at = -1;
        for (String part : parts) {
            int found = printed.indexOf(part, at + 1);
            assertTrue(found > at, part + " is missing or out of order in:\n" + printed);
            at = found;
        }
        assertTrue(printed.endsWith("\nreport/index.html"), printed);
        for (FaultKind kind : FaultKind.values()) {
            assertEquals(1, rows(printed, kind).size(), kind.label());
        }
        assertTrue(rows(printed, FaultKind.DUPLICATE_INSIDE_TOLERANCE).get(0).contains(" 2xx "), printed);
        assertTrue(rows(printed, FaultKind.STALE_REPLAY).get(0).contains(" 4xx "), printed);
        assertTrue(printed.contains("reference receiver: no violation found in 3 seeded runs, 0 false alarms\n"));
        assertTrue(printed.contains("reference receiver on port ") && printed.contains(": 7 of 7 probe cases"));
        // Parts 2, 4 and 6 show the planted receivers. The careless one accepts what the reference rejects.
        List<String> stale = List.of(rows(printed, FaultKind.STALE_REPLAY).get(0).split(" +"));
        String sent = stale.get(stale.size() - 1);
        assertEquals(List.of("4xx", sent, "of", sent, "0", "of", sent), stale.subList(stale.size() - 7, stale.size()));
        int planted = PlantedCatalogue.receivers().size();
        String rounds = " (rounds recorded: evidence/round1.txt, evidence/round2.txt)\n";
        assertTrue(printed.contains("\ncurrent checks: " + planted + " planted, " + planted + " caught, 0 not caught"
                + rounds), printed);
        assertTrue(printed.contains("\nP01-no-signature-check receiver on port "), printed);
        assertTrue(!printed.contains(ConsoleReport.NOT_REGISTERED), printed);
    }

    /** A receiver that never drains, given as the correct one and as a planted one, so every part shows it. */
    @Test
    void theDemoExitsOneWhenACorrectReceiverBreaksAnInvariant(@TempDir Path dir) throws IOException {
        ReceiverFactory neverDrains = config -> new ReferenceReceiver(config) {
            @Override
            public void drain() {
            }
        };
        Planted broken = new Planted("never-drains", "never drains its inbox", "same-folder", neverDrains);
        ConsoleReport report = ConsoleReport.run(List.of(0L, 1L), Schemes.byName("timestamped-base64"),
                List.of(broken), List.of(broken), Optional.of(broken));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Path page = dir.resolve("index.html");
        assertEquals(1, ConsoleReport.print(report, page, false, new PrintStream(bytes, true, StandardCharsets.UTF_8)));
        String printed = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(printed.contains("never-drains receiver: violations found in 2 of 2 seeded runs, "), printed);
        assertTrue(printed.contains("\ncurrent checks: 1 planted, 1 caught, 0 not caught (rounds recorded: "), printed);
        assertTrue(printed.contains("\nnever-drains CAUGHT, never drains its inbox, caught by R"), printed);
        assertTrue(printed.contains("never-drains receiver on port "), printed);
        assertTrue(Files.readString(page, StandardCharsets.UTF_8).contains("never-drains CAUGHT"));
    }

    @Test
    void badUsageIsExitTwoWithTheUsageLineOrTheReason() {
        assertEquals("2: " + Main.USAGE, run());
        assertEquals("2: " + Main.USAGE, run("nonsense"));
        assertEquals("2: unknown option: --bogus", run("demo", "--bogus", "1"));
        assertEquals("2: no value after --seeds", run("demo", "--open", "--seeds"));
        assertEquals("2: --seeds must be at least 1", run("demo", "--seeds", "0"));
        assertEquals("2: unknown scheme: nope", run("demo", "--scheme", "nope"));
        for (String command : List.of("demo", "sample", "counts", "trace", "report", "idempotency", "vectors",
                "scoreboard", "probe")) {
            assertTrue(Main.USAGE.contains(" " + command), command);
        }
    }

    /** trace and report write into the repo, so their writers are tested into a temporary folder elsewhere. */
    @Test
    void theCommandsThatOnlyReadExitZero() {
        assertEquals("0: " + Counts.block().strip(), run("counts"));
        assertTrue(run("idempotency").startsWith("0: ID1 "));
        assertTrue(run("vectors").matches("(?s)0: .* as expected, 0 mismatches"));
        int planted = PlantedCatalogue.receivers().size();
        assertTrue(run("scoreboard").matches("(?s)0: .*\n" + planted + " planted items are registered\n.*"));
        assertTrue(run("sample").startsWith("0: Fault matrix: "));
    }
}
