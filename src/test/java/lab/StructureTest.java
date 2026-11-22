package lab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import lab.report.LineCounter;

/** Holds the whole repo to the size limits, and to the rule that a class with tests is named ...Test. */
class StructureTest {

    private final LineCounter.Totals totals = LineCounter.count(Path.of(""));

    @Test
    void theRepoIsWithinTheThreeSizeLimits() {
        assertTrue(totals.files() > 0, "no Java files found: run from the repo root");
        assertTrue(totals.codeLines() <= LineCounter.MAX_TOTAL_LINES,
                totals.codeLines() + " Java lines, the cap is " + LineCounter.MAX_TOTAL_LINES);
        assertTrue(totals.longestLine() <= LineCounter.MAX_LINE_LENGTH,
                totals.longestLine() + " characters at " + totals.longestLineAt());
        assertTrue(totals.largestClass() <= LineCounter.MAX_CLASS_LINES,
                totals.largestClass() + " lines in " + totals.largestClassFile());
    }

    /**
     * Surefire only runs classes named like ...Test, so a test in any other class would be skipped silently.
     * The file text is searched for the annotation, because the repo uses no reflection. A helper class that
     * only mentions the annotation is flagged too, which errs on the safe side.
     */
    @Test
    void everyFileUnderSrcTestThatHoldsATestIsNamedTest() throws IOException {
        List<String> wronglyNamed = new ArrayList<>();
        for (LineCounter.FileCount file : totals.perFile()) {
            String source = Files.readString(Path.of(file.path()), StandardCharsets.UTF_8);
            boolean holdsATest = source.contains("@Test") || source.contains("@ParameterizedTest");
            if (file.path().startsWith("src/test/") && !file.path().endsWith("Test.java") && holdsATest) {
                wronglyNamed.add(file.path());
            }
        }
        assertEquals(List.of(), wronglyNamed);
    }
}
