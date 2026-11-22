package lab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Source and docs files are ASCII only. A character outside ASCII is written as a unicode escape. */
class AsciiSourceTest {

    private static final List<String> CHECKED_ENDINGS =
            List.of("java", "md", "yml", "cmd", "sh", "py", "properties", "csv");
    private static final List<String> SKIPPED_FOLDERS = List.of(".git", "target");

    @Test
    void noSourceOrDocsFileHoldsAByteAtOrAbove128() throws IOException {
        Path root = Path.of("").toAbsolutePath();
        List<String> checked = new ArrayList<>();
        List<String> offenders = new ArrayList<>();
        for (Path file : filesToCheck(root)) {
            String shown = root.relativize(file).toString().replace('\\', '/');
            checked.add(shown);
            byte[] bytes = Files.readAllBytes(file);
            for (int i = 0; i < bytes.length; i++) {
                // A byte at or above 128 is negative as a Java byte.
                if (bytes[i] < 0) {
                    offenders.add(shown + " at byte " + i);
                    break;
                }
            }
        }
        assertTrue(checked.contains("src/test/java/lab/AsciiSourceTest.java"), "run from the repo root");
        assertTrue(checked.contains(".github/workflows/ci.yml") && checked.contains("DECISIONS.md"), "walk missed");
        assertEquals(List.of(), offenders);
    }

    /** The two skipped folders are left out before the walk, so files that a running build writes are never opened. */
    private static List<Path> filesToCheck(Path root) throws IOException {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> top = Files.list(root)) {
            for (Path entry : top.filter(p -> !SKIPPED_FOLDERS.contains(p.getFileName().toString())).toList()) {
                try (Stream<Path> walk = Files.walk(entry)) {
                    walk.filter(p -> Files.isRegularFile(p) && hasCheckedEnding(p)).forEach(files::add);
                }
            }
        }
        return files;
    }

    private static boolean hasCheckedEnding(Path file) {
        String name = file.getFileName().toString();
        return CHECKED_ENDINGS.contains(name.substring(name.lastIndexOf('.') + 1));
    }
}
