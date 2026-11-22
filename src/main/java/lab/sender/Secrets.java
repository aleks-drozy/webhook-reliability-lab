package lab.sender;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import lab.sig.Schemes;
import lab.sig.SignatureScheme;

/**
 * The three made-up secrets the sender signs with: the current one, the previous one (used while a secret is
 * rolled) and a wrong one that no receiver accepts.
 */
public record Secrets(String current, String previous, String wrong) {

    /** The example config, opened relative to the repo root. */
    public static final String EXAMPLE_FILE = "config.example.properties";

    /** Everything in the config file: the secrets, the tolerance in seconds and the signature scheme. */
    public record Config(Secrets secrets, long toleranceSec, SignatureScheme scheme) {
    }

    /**
     * Reads a config file as UTF-8. The keys are secret.current, secret.previous, secret.wrong, tolerance.seconds
     * and scheme. A missing key is an IllegalArgumentException that names it.
     */
    public static Config load(Path file) {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + file.toString().replace('\\', '/'), e);
        }
        Secrets secrets = new Secrets(required(properties, "secret.current"), required(properties, "secret.previous"),
                required(properties, "secret.wrong"));
        long tolerance = Long.parseLong(required(properties, "tolerance.seconds"));
        return new Config(secrets, tolerance, Schemes.byName(required(properties, "scheme")));
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("the config has no value for " + key);
        }
        return value;
    }
}
