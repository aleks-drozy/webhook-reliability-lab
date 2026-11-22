package lab.sig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import lab.event.Event;
import lab.event.EventCodec;

/**
 * Builds the text of vectors/vectors.tsv. The committed file was written once by this class and is pinned by
 * a test, and the class stays here so the file can be rebuilt byte for byte. From the repo root:
 * java src/main/java/lab/sig/VectorGenerator.java vectors/vectors.tsv
 *
 * <p>Every row carries one fault or none. Each body is a synthetic order.paid event for an order of its own,
 * so a receiver that wrongly accepts a row would change its state.
 */
public final class VectorGenerator {

    /** Made-up secrets, the same strings as in config.example.properties. */
    static final String CURRENT = "demo-secret-not-real-0001";
    static final String PREVIOUS = "demo-secret-not-real-0000";
    static final String WRONG = "demo-secret-not-real-9999";
    static final long TOLERANCE = 300L;

    /** A made-up signing time in epoch seconds. */
    private static final long SIGNED_AT = 1_800_000_600L;
    private static final long NOW = SIGNED_AT + 10;
    private static final List<String> NEW_ONLY = List.of(CURRENT);
    private static final List<String> OLD_ONLY = List.of(PREVIOUS);
    private static final List<String> OLD_AND_NEW = List.of(PREVIOUS, CURRENT);

    private final SignatureScheme scheme;
    private final String shortName;
    private final StringBuilder out;
    private int rows;

    private VectorGenerator(SignatureScheme scheme, StringBuilder out) {
        this.scheme = scheme;
        this.shortName = scheme.name().substring("timestamped-".length());
        this.out = out;
    }

    public static void main(String[] args) throws IOException {
        Files.write(Path.of(args[0]), text().getBytes(StandardCharsets.US_ASCII));
    }

    /** The whole file: the column names, then the same rows for each scheme. Lines end with a line feed. */
    public static String text() {
        StringBuilder out = new StringBuilder(VectorFile.COLUMNS).append('\n');
        for (SignatureScheme scheme : Schemes.all()) {
            new VectorGenerator(scheme, out).addRows();
        }
        return out.toString();
    }

    private void addRows() {
        signedRow("valid", "valid", NEW_ONLY, NEW_ONLY, NOW, Verdict.VALID);
        signedRow("valid", "edge_old", NEW_ONLY, NEW_ONLY, SIGNED_AT + TOLERANCE, Verdict.VALID);
        signedRow("valid", "edge_future", NEW_ONLY, NEW_ONLY, SIGNED_AT - TOLERANCE, Verdict.VALID);

        // The body is swapped after signing for a paid event of another order.
        byte[] original = body("tampered");
        row("tampered-body", NEW_ONLY, original, body("tampered_swapped_in"), sign(original), NEW_ONLY, NOW,
                Verdict.NO_MATCHING_SIGNATURE);
        // The body is re-spaced first and then signed, so it is a valid delivery of bytes that are not compact.
        byte[] respaced = respace(body("respaced"));
        row("respaced-body", NEW_ONLY, respaced, respaced, sign(respaced), NEW_ONLY, NOW, Verdict.VALID);

        signedRow("wrong-secret", "wrong_secret", List.of(WRONG), NEW_ONLY, NOW, Verdict.NO_MATCHING_SIGNATURE);
        signedRow("stale", "stale", NEW_ONLY, NEW_ONLY, SIGNED_AT + TOLERANCE + 1, Verdict.TIMESTAMP_TOO_OLD);
        signedRow("future", "future", NEW_ONLY, NEW_ONLY, SIGNED_AT - TOLERANCE - 1, Verdict.TIMESTAMP_IN_FUTURE);

        String t = "t=" + SIGNED_AT;
        headerRow("missing-header", "missing", VectorFile.NO_HEADER, Verdict.MISSING_HEADER);
        headerRow("malformed-header", "no_t", sign(body("no_t")).replace(t + ",", ""), Verdict.MALFORMED_HEADER);
        headerRow("malformed-header", "bad_t", sign(body("bad_t")).replace(t, "t=soon"), Verdict.MALFORMED_HEADER);
        headerRow("malformed-header", "no_equals", sign(body("no_equals")) + ",broken", Verdict.MALFORMED_HEADER);

        signedRow("rolled-secret", "rolled_new", OLD_AND_NEW, NEW_ONLY, NOW, Verdict.VALID);
        signedRow("rolled-secret", "rolled_old", OLD_AND_NEW, OLD_ONLY, NOW, Verdict.VALID);

        // The right signature, but under v0, so a receiver that trusts v0 would accept it.
        headerRow("v0-only", "v0_only", sign(body("v0_only")).replace(",v1=", ",v0="), Verdict.NO_MATCHING_SIGNATURE);
        String decorated = sign(body("unknown")).replace(",v1=", ",note=synthetic,v0=ignored,v1=") + ",trace=1";
        headerRow("unknown-entries", "unknown", decorated, Verdict.VALID);

        // The same event and the same header as the first row, delivered again two minutes later.
        signedRow("duplicate", "valid", NEW_ONLY, NEW_ONLY, NOW + 120, Verdict.VALID);
    }

    /** A row whose header is exactly what the sender signed and whose body is delivered unchanged. */
    private void signedRow(String caseName, String label, List<String> signWith, List<String> accept, long now,
            Verdict expect) {
        byte[] body = body(label);
        row(caseName, signWith, body, body, scheme.sign(body, signWith, SIGNED_AT), accept, now, expect);
    }

    /** A row that differs from a valid one only in its header. */
    private void headerRow(String caseName, String label, String header, Verdict expect) {
        byte[] body = body(label);
        row(caseName, NEW_ONLY, body, body, header, NEW_ONLY, NOW, expect);
    }

    private void row(String caseName, List<String> signWith, byte[] signed, byte[] delivered, String header,
            List<String> accept, long now, Verdict expect) {
        rows++;
        String id = String.format(Locale.ROOT, "%s-%02d", shortName, rows);
        Base64.Encoder base64 = Base64.getEncoder();
        out.append(String.join("\t", id, scheme.name(), caseName, String.join(VectorFile.SECRET_SEPARATOR, signWith),
                Long.toString(SIGNED_AT), base64.encodeToString(signed), base64.encodeToString(delivered), header,
                String.join(VectorFile.SECRET_SEPARATOR, accept), Long.toString(now), Long.toString(TOLERANCE),
                expect.name()));
        out.append('\n');
    }

    private String sign(byte[] body) {
        return scheme.sign(body, NEW_ONLY, SIGNED_AT);
    }

    /** A paid event for an order named after the scheme and the label, written by EventCodec. */
    private byte[] body(String label) {
        String name = shortName + "_" + label;
        return EventCodec.encode(new Event("evt_" + name, Event.ORDER_PAID, "ord_" + name, null, SIGNED_AT));
    }

    /** Adds a space after every comma and colon between tokens. The ids hold neither character. */
    private static byte[] respace(byte[] compactJson) {
        String text = new String(compactJson, StandardCharsets.US_ASCII);
        return text.replace(",\"", ", \"").replace("\":", "\": ").getBytes(StandardCharsets.US_ASCII);
    }
}
