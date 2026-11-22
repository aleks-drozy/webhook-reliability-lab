package lab.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import lab.planted.PlantedCatalogue;
import lab.planted.Scoreboard;

/** The console output of demo, sample, counts and scoreboard is ASCII only (spec section 3). */
class AsciiOutputTest {

    @Test
    void demoSampleCountsAndScoreboardPrintNoCharacterAtOrAbove128(@TempDir Path dir) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        ConsoleReport demo = ConsoleReport.run(List.of(0L, 1L), ConsoleReport.config().scheme(),
                PlantedCatalogue.correctReceivers(), PlantedCatalogue.receivers(), PlantedCatalogue.careless());
        assertEquals(0, ConsoleReport.print(demo, dir.resolve("index.html"), false, out));
        assertEquals(0, Scoreboard.command(Map.of(), out));
        out.print(SampleOutput.block());
        out.print(Counts.block());
        String printed = bytes.toString(StandardCharsets.UTF_8);
        assertTrue(printed.contains("Fault matrix") && printed.contains("scoreboard round"), printed);
        for (int i = 0; i < printed.length(); i++) {
            assertTrue(printed.charAt(i) < 128, "character " + (int) printed.charAt(i) + " at index " + i);
        }
    }
}
