package lab;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The probe command stops with exit code 2 in the order of plan point P18, each time with its own message. */
class ProbeCommandTest {

    private static final String[] REMOTE = {"probe", "--url", "http://example.org/hook", "--scheme", "timestamped-hex",
        "--secret-env", "LAB_SECRET"};

    /** Runs Main with this environment in place of the real one, and returns "exit code: printed text". */
    private static String run(Map<String, String> env, String... args) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int code = Main.run(args, new PrintStream(bytes, true, StandardCharsets.UTF_8), env::get);
        return code + ": " + bytes.toString(StandardCharsets.UTF_8).strip();
    }

    @Test
    void aHostThatIsNotLoopbackIsRefused() {
        Map<String, String> env = Map.of("LAB_SECRET", "demo-secret-not-real-0001");
        assertEquals("2: refused: host is not loopback", run(env, REMOTE));
    }

    @Test
    void anUnsetVariableComesBeforeTheHostAndHasItsOwnMessage() {
        assertEquals("2: the environment variable LAB_SECRET is not set", run(Map.of(), REMOTE));
    }

    @Test
    void allowRemoteIsAnUnknownOption() {
        assertEquals("2: unknown option: --allow-remote", run(Map.of(), "probe", "--allow-remote"));
    }
}
