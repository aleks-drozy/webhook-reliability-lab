package lab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import lab.planted.Register;
import lab.sender.Secrets;
import lab.sig.VectorFile;

/**
 * Every data file the code opens is named in the case used on disk. Windows would open a wrongly cased name and
 * a Linux runner would not, so the mistake would show only in CI.
 */
class FixturePathCaseTest {

    /** The paths as the code spells them. README.md and RULES.md are opened by the doc tests. */
    private static final List<String> DATA_PATHS = List.of(Secrets.EXAMPLE_FILE, VectorFile.PATH,
            Register.REGISTER_FILE, Register.PREDICTIONS_FILE, "README.md", "RULES.md");

    @Test
    void eachDataPathEqualsItsSpellingFromToRealPath() throws IOException {
        Path root = Path.of("").toRealPath();
        for (String path : DATA_PATHS) {
            String onDisk = root.relativize(Path.of(path).toRealPath()).toString().replace('\\', '/');
            assertEquals(path, onDisk);
        }
    }
}
