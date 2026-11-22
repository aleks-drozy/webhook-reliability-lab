package lab.report;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LineCounterTest {

    @Test
    void blankLinesAndLineCommentsAreNotCounted() {
        List<String> lines = List.of("package a;", "", "   ", "// a note", "  // an indented note", "class A {", "}");
        assertEquals(3, LineCounter.countFile("A.java", lines).codeLines());
    }

    @Test
    void blockCommentLinesAreNotCounted() {
        List<String> lines = List.of("/**", " * Javadoc.", " */", "class A {", "    /* one line */", "}");
        assertEquals(2, LineCounter.countFile("A.java", lines).codeLines());
    }

    @Test
    void codeAfterTheEndOfABlockCommentIsCounted() {
        List<String> lines = List.of("/* note */ int a;", "/* open", "still open", "closed */ int b;", "/* x */ // y");
        assertEquals(2, LineCounter.countFile("A.java", lines).codeLines());
    }

    @Test
    void aCommentThatTrailsCodeDoesNotRemoveTheLine() {
        List<String> lines = List.of("int a; // why", "int b; /* why */");
        assertEquals(2, LineCounter.countFile("A.java", lines).codeLines());
    }

    @Test
    void longestLineIsMeasuredOverEveryLineAndReportsItsNumber() {
        List<String> lines = List.of("int a;", "// a comment that is the longest line here", "int b;");
        LineCounter.FileCount count = LineCounter.countFile("A.java", lines);
        assertEquals(lines.get(1).length(), count.longestLine());
        assertEquals(2, count.longestLineNumber());
    }

    @Test
    void totalsPickTheLargestClassAndTheLongestLineAcrossFiles(@TempDir Path root) throws IOException {
        String longLine = "    int aLongerLineThanAnyOther = 1;";
        write(root, "src/main/java/p/Small.java", "package p;", "class Small {", "}");
        write(root, "src/test/java/p/Big.java", "package p;", "class Big {", longLine, "    int b;", "}");
        write(root, "src/main/java/p/notes.txt", "not Java, so not counted at all, however long this line may be");
        LineCounter.Totals totals = LineCounter.count(root);
        assertEquals(2, totals.files());
        assertEquals(8, totals.codeLines());
        assertEquals(5, totals.largestClass());
        assertEquals("src/test/java/p/Big.java", totals.largestClassFile());
        assertEquals("src/test/java/p/Big.java:3", totals.longestLineAt());
        assertEquals(longLine.length(), totals.longestLine());
    }

    @Test
    void anEmptySourceTreeCountsAsZero(@TempDir Path root) throws IOException {
        Files.createDirectories(root.resolve("src"));
        LineCounter.Totals totals = LineCounter.count(root);
        assertEquals(0, totals.files());
        assertEquals(0, totals.codeLines());
        assertEquals("none", totals.largestClassFile());
        assertEquals("none", totals.longestLineAt());
    }

    private static void write(Path root, String relative, String... lines) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.write(file, List.of(lines), StandardCharsets.UTF_8);
    }
}
