package lab.report;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** What a reader sees first stays short, and the README never prints a count of JUnit tests (spec section 15). */
class ReadmeFirstScreenTest {

    private static final Pattern TEST_COUNT = Pattern.compile("(?i)\\b\\d[\\d,]*\\s+(junit\\s+)?tests?\\b|tests run:");

    @Test
    void noProseSentenceAboveTheFirstSectionIsOver25Words() throws IOException {
        String readme = Files.readString(Path.of("README.md"), StandardCharsets.UTF_8).replace("\r\n", "\n");
        int firstSection = readme.indexOf("\n## ");
        assertTrue(firstSection > 0, "README.md has no ## heading");
        // Prose only: code blocks, marker comments and heading lines are left out.
        String prose = readme.substring(0, firstSection).replaceAll("(?s)```.*?```", "\n\n")
                .replaceAll("(?s)<!--.*?-->", "\n\n").replaceAll("(?m)^#.*$", "\n\n");
        for (String sentence : prose.split("[.!?](\\s|$)|\\n\\s*\\n")) {
            String[] words = sentence.strip().split("\\s+");
            assertTrue(words.length <= 25, words.length + " words: " + sentence.strip());
        }
    }

    @Test
    void theReadmeHoldsNoTestCount() throws IOException {
        Matcher count = TEST_COUNT.matcher(Files.readString(Path.of("README.md"), StandardCharsets.UTF_8));
        assertFalse(count.find(), () -> "a test count in README.md: " + count.group());
    }
}
