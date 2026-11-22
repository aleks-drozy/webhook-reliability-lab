package lab.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import lab.check.CheckCatalogue;
import lab.planted.Register;
import lab.sig.VectorFile;

class CountsTest {

    @Test
    void blockHasFourAsciiLinesWithTheCountedFigures() {
        LineCounter.Totals totals = LineCounter.count(Path.of("").toAbsolutePath());
        String block = Counts.block();
        String[] lines = block.split("\n");
        assertEquals(4, lines.length, block);
        assertTrue(lines[0].startsWith("Java lines "), block);
        assertTrue(lines[0].contains(": " + totals.codeLines() + " in " + totals.files() + " files"), block);
        assertTrue(lines[1].startsWith("Longest line: " + totals.longestLine() + " characters at src/"), block);
        assertTrue(lines[2].startsWith("Largest class: " + totals.largestClass() + " lines in src/"), block);
        assertEquals("Checks in the catalogue: " + CheckCatalogue.receiverChecks().size() + " receiver checks and "
                + CheckCatalogue.idempotencyChecks().size() + " idempotency checks; vector rows: "
                + VectorFile.read(Path.of(VectorFile.PATH)).size() + "; planted items registered: "
                + Register.load().ids().size(), lines[3]);
        for (int i = 0; i < block.length(); i++) {
            assertTrue(block.charAt(i) < 128, "non-ASCII character at index " + i);
        }
        assertFalse(block.contains("\\"), block);
        assertFalse(block.contains("\r"), block);
    }
}
