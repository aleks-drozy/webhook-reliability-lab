package lab.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The sample and numbers blocks in README.md are pasted from the sample and counts commands. This test fails as
 * soon as either drifts from what the command prints now. Line ends are normalised to line feeds first.
 */
class ReadmeBlocksTest {

    /** The text between the two marker comments, without the code fence around it. */
    private static String block(String readme, String name) {
        String start = "<!-- " + name + ":start -->";
        int from = readme.indexOf(start);
        int to = readme.indexOf("<!-- " + name + ":end -->");
        assertTrue(from >= 0 && to > from, "README.md has no " + name + " markers in order");
        String fenced = readme.substring(from + start.length(), to).strip();
        assertTrue(fenced.startsWith("```text\n") && fenced.endsWith("\n```"), "the " + name + " block is not fenced");
        return fenced.substring("```text\n".length(), fenced.length() - "\n```".length());
    }

    private static String normalised(String text) {
        return text.replace("\r\n", "\n").strip();
    }

    @Test
    void theSampleAndNumbersBlocksEqualWhatTheCommandsPrintNow() throws IOException {
        String readme = normalised(Files.readString(Path.of("README.md"), StandardCharsets.UTF_8));
        assertEquals(normalised(SampleOutput.block()), block(readme, "sample"), "paste the output of sample");
        assertEquals(normalised(Counts.block()), block(readme, "numbers"), "paste the output of counts");
    }
}
