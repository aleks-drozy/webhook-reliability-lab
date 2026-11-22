package lab.sig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads vectors/vectors.tsv: one header line with the column names, then one signature test vector per line.
 * Cells are separated by tabs and lines end with a line feed. SCHEMES.md describes the conventions.
 */
public final class VectorFile {

    /** The path from the repo root, spelled as it is on disk. */
    public static final String PATH = "vectors/vectors.tsv";

    public static final String COLUMNS = "id\tscheme\tcase\tsign_secrets\tsign_timestamp\tsigned_body_b64"
            + "\tdelivered_body_b64\theader\taccept_secrets\tnow\ttolerance\texpect";

    /** What the header cell holds when no signature header is sent at all. */
    public static final String NO_HEADER = "-";

    /** Several secrets in one cell are separated by this character. */
    public static final String SECRET_SEPARATOR = "|";

    /**
     * One row, with one field per column. The bodies are decoded from Base64. The header is null when the row
     * says that no header is sent. The signed body is what the sender signed and the delivered body is what
     * the receiver gets: they differ only in the tampered-body case.
     */
    public record Vector(String id, String scheme, String caseName, List<String> signSecrets, long signTimestamp,
            byte[] signedBody, byte[] deliveredBody, String header, List<String> acceptSecrets, long now,
            long tolerance, Verdict expect) {
    }

    private VectorFile() {
    }

    /** Throws IllegalArgumentException, with the line number, for a file that does not have this shape. */
    public static List<Vector> read(Path file) {
        String text;
        try {
            text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + file, e);
        }
        String[] lines = text.split("\n", -1);
        if (!lines[0].equals(COLUMNS)) {
            throw new IllegalArgumentException("line 1: the column names are not the expected ones");
        }
        // The file ends with a line feed, so the last element of the split is empty and is not a row.
        if (!lines[lines.length - 1].isEmpty()) {
            throw new IllegalArgumentException("the last line does not end with a line feed");
        }
        List<Vector> vectors = new ArrayList<>();
        for (int i = 1; i < lines.length - 1; i++) {
            try {
                vectors.add(row(lines[i].split("\t", -1)));
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("line " + (i + 1) + ": " + e.getMessage(), e);
            }
        }
        return List.copyOf(vectors);
    }

    private static Vector row(String[] cells) {
        if (cells.length != 12) {
            throw new IllegalArgumentException("expected 12 cells, found " + cells.length);
        }
        Base64.Decoder base64 = Base64.getDecoder();
        String header = cells[7].equals(NO_HEADER) ? null : cells[7];
        return new Vector(cells[0], cells[1], cells[2], secrets(cells[3]), Long.parseLong(cells[4]),
                base64.decode(cells[5]), base64.decode(cells[6]), header, secrets(cells[8]),
                Long.parseLong(cells[9]), Long.parseLong(cells[10]), Verdict.valueOf(cells[11]));
    }

    private static List<String> secrets(String cell) {
        return List.of(cell.split(Pattern.quote(SECRET_SEPARATOR), -1));
    }
}
