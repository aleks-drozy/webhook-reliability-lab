package lab.sig;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import lab.event.Event;
import lab.event.EventCodec;

class VectorFileTest {

    /** The file is committed once and then pinned. A change to it must be a decision, not an accident. */
    private static final String PINNED_SHA256 = "f42b0a4059eb3c5a1cfddae107b8c9be1e49619320039ad2f9c86ad239f61245";

    private static final List<String> CASES = List.of("valid", "tampered-body", "respaced-body", "wrong-secret",
            "stale", "future", "missing-header", "malformed-header", "rolled-secret", "v0-only", "unknown-entries",
            "duplicate");

    private final List<VectorFile.Vector> vectors = VectorFile.read(Path.of(VectorFile.PATH));

    @Test
    void theFileHasThePinnedHashAndIsByteForByteWhatTheGeneratorWrites() throws IOException,
            NoSuchAlgorithmException {
        byte[] onDisk = Files.readAllBytes(Path.of(VectorFile.PATH));
        String sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(onDisk));
        assertEquals(PINNED_SHA256, sha256, "vectors/vectors.tsv is not the pinned file");
        assertArrayEquals(onDisk, VectorGenerator.text().getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void thereAreAtLeast30RowsWithUniqueIdsAndAllTwelveCasesForBothSchemes() {
        assertTrue(vectors.size() >= 30, vectors.size() + " rows");
        Set<String> ids = new HashSet<>();
        Set<String> schemeAndCase = new HashSet<>();
        for (VectorFile.Vector v : vectors) {
            assertTrue(ids.add(v.id()), "id used twice: " + v.id());
            assertTrue(CASES.contains(v.caseName()), v.id() + " has an unknown case: " + v.caseName());
            schemeAndCase.add(v.scheme() + " " + v.caseName());
        }
        assertEquals(12, CASES.size());
        for (SignatureScheme scheme : Schemes.all()) {
            for (String caseName : CASES) {
                assertTrue(schemeAndCase.contains(scheme.name() + " " + caseName), scheme.name() + " " + caseName);
            }
        }
        assertEquals(2 * CASES.size(), schemeAndCase.size());
    }

    @Test
    void everyRowGetsItsExpectedVerdictFromTheJavaVerifier() {
        Set<Verdict> verdicts = new HashSet<>();
        for (VectorFile.Vector v : vectors) {
            SignatureScheme scheme = Schemes.byName(v.scheme());
            Verdict actual = scheme.verify(v.deliveredBody(), v.header(), v.acceptSecrets(), v.now(), v.tolerance());
            assertEquals(v.expect(), actual, v.id() + " " + v.caseName());
            verdicts.add(actual);
        }
        assertEquals(Set.of(Verdict.values()), verdicts, "every verdict has at least one row");
    }

    @Test
    void bodiesAreSyntheticEventsAndOnlyTheNamedCasesChangeThem() {
        for (VectorFile.Vector v : vectors) {
            Event delivered = EventCodec.decode(v.deliveredBody());
            assertEquals(Event.ORDER_PAID, EventCodec.decode(v.signedBody()).type(), v.id());
            assertEquals(Event.ORDER_PAID, delivered.type(), v.id());
            boolean deliveredAsSigned = Arrays.equals(v.signedBody(), v.deliveredBody());
            assertEquals(!v.caseName().equals("tampered-body"), deliveredAsSigned, v.id());
            // A receiver that parses the body and writes it out again gets other bytes for the re-spaced row.
            boolean compact = Arrays.equals(v.deliveredBody(), EventCodec.encode(delivered));
            assertEquals(!v.caseName().equals("respaced-body"), compact, v.id());
            assertEquals(v.caseName().equals("missing-header"), v.header() == null, v.id());
        }
    }

    /** Each row: the text to find in the generated file, what replaces it, and how the message must start. */
    @Test
    void aFileOfTheWrongShapeIsRefusedWithTheLineNumber(@TempDir Path folder) throws IOException {
        String good = VectorGenerator.text();
        String[][] broken = {
            {"id\tscheme", "scheme\tid", "line 1: "},
            {"\n", "\r\n", "line 1: "},
            {"\tVALID\n", "\tFINE\n", "line 2: "},
            {"hex-02\t", "hex-02", "line 3: expected 12 cells, found 11"},
            {"1800000600\t", "soon\t", "line 2: "},
            {"\tMISSING_HEADER\n", "\tMISSING_HEADER", "line 10: "},
            {"\tVALID\nbase64-17", "\tVALID\n\nbase64-17", "line 35: expected 12 cells, found 1"},
        };
        Path file = folder.resolve("vectors.tsv");
        for (String[] row : broken) {
            assertTrue(good.contains(row[0]), "row does not match the file: " + row[0]);
            Files.writeString(file, good.replaceFirst(row[0], row[1]), StandardCharsets.US_ASCII);
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> VectorFile.read(file));
            assertTrue(e.getMessage().startsWith(row[2]), row[2] + " but was: " + e.getMessage());
        }
        Files.writeString(file, good.substring(0, good.length() - 1), StandardCharsets.US_ASCII);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> VectorFile.read(file));
        assertEquals("the last line does not end with a line feed", e.getMessage());
        Files.writeString(file, good, StandardCharsets.US_ASCII);
        assertEquals(vectors.size(), VectorFile.read(file).size());
    }

    @Test
    void theExampleConfigHoldsTheMadeUpSecretsAndTheToleranceTheVectorsUse() throws IOException {
        Properties config = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of("config.example.properties"), StandardCharsets.UTF_8)) {
            config.load(reader);
        }
        assertEquals(VectorGenerator.CURRENT, config.getProperty("secret.current"));
        assertEquals(VectorGenerator.PREVIOUS, config.getProperty("secret.previous"));
        assertEquals(VectorGenerator.WRONG, config.getProperty("secret.wrong"));
        assertEquals(Long.toString(VectorGenerator.TOLERANCE), config.getProperty("tolerance.seconds"));
        assertEquals("timestamped-hex", Schemes.byName(config.getProperty("scheme")).name());
    }
}
