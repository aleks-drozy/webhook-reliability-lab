package lab.sig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class SchemeTest {

    private static final byte[] BODY = ascii("{\"id\":\"evt_1\"}");
    private static final byte[] OTHER_BODY = ascii("{\"id\":\"evt_2\"}");
    private static final long T = 1_800_000_000L;
    private static final long TOLERANCE = 300L;
    private static final List<String> OLD = List.of("demo-secret-not-real-0000");
    private static final List<String> NEW = List.of("demo-secret-not-real-0001");
    private static final List<String> BOTH = List.of(OLD.get(0), NEW.get(0));
    private static final UnaryOperator<String> AS_SIGNED = header -> header;

    /**
     * One delivery. The body BODY is signed at time T with signWith, the header is then changed by
     * headerChange, and the receiver checks the delivered body against the accept list at time now.
     */
    private record Case(String label, List<String> signWith, UnaryOperator<String> headerChange, byte[] delivered,
            List<String> accept, long now, Verdict expected) {
    }

    private static final List<Case> CASES = List.of(
        new Case("valid", NEW, AS_SIGNED, BODY, NEW, T + 10, Verdict.VALID),
        new Case("exactly at the old edge", NEW, AS_SIGNED, BODY, NEW, T + TOLERANCE, Verdict.VALID),
        new Case("one second too old", NEW, AS_SIGNED, BODY, NEW, T + TOLERANCE + 1, Verdict.TIMESTAMP_TOO_OLD),
        new Case("exactly at the future edge", NEW, AS_SIGNED, BODY, NEW, T - TOLERANCE, Verdict.VALID),
        new Case("one second too new", NEW, AS_SIGNED, BODY, NEW, T - TOLERANCE - 1, Verdict.TIMESTAMP_IN_FUTURE),
        new Case("no header", NEW, header -> null, BODY, NEW, T, Verdict.MISSING_HEADER),
        new Case("empty header", NEW, header -> "", BODY, NEW, T, Verdict.MALFORMED_HEADER),
        new Case("timestamp not a number", NEW, header -> header.replace("t=" + T, "t=soon"), BODY, NEW, T,
                Verdict.MALFORMED_HEADER),
        new Case("tampered body", NEW, AS_SIGNED, OTHER_BODY, NEW, T, Verdict.NO_MATCHING_SIGNATURE),
        new Case("wrong secret", OLD, AS_SIGNED, BODY, NEW, T, Verdict.NO_MATCHING_SIGNATURE),
        new Case("receiver has no secret", NEW, AS_SIGNED, BODY, List.of(), T, Verdict.NO_MATCHING_SIGNATURE),
        new Case("timestamp changed after signing", NEW, header -> header.replace("t=" + T, "t=" + (T + 1)), BODY,
                NEW, T, Verdict.NO_MATCHING_SIGNATURE),
        new Case("the right signature under v0 only", NEW, header -> header.replace("v1=", "v0="), BODY, NEW, T,
                Verdict.NO_MATCHING_SIGNATURE),
        new Case("unknown entries beside v1", NEW, header -> header.replace(",v1=", ",v0=zz,v1=") + ",extra=1",
                BODY, NEW, T, Verdict.VALID),
        new Case("rolled secret, receiver has the new one", BOTH, AS_SIGNED, BODY, NEW, T, Verdict.VALID),
        new Case("rolled secret, receiver has the old one", BOTH, AS_SIGNED, BODY, OLD, T, Verdict.VALID),
        new Case("receiver accepts both, sender uses one", NEW, AS_SIGNED, BODY, BOTH, T, Verdict.VALID),
        new Case("only the second v1 matches", NEW, header -> header.replace(",v1=", ",v1=junk,v1="), BODY, NEW, T,
                Verdict.VALID),
        // The order of the verdicts: a malformed header first, then the signature, then the timestamp.
        new Case("malformed and stale", NEW, header -> header + ",v1=", BODY, NEW, T + 9_999,
                Verdict.MALFORMED_HEADER),
        new Case("wrong secret and stale", OLD, AS_SIGNED, BODY, NEW, T + 9_999, Verdict.NO_MATCHING_SIGNATURE),
        new Case("tampered and from the future", NEW, AS_SIGNED, OTHER_BODY, NEW, T - 9_999,
                Verdict.NO_MATCHING_SIGNATURE),
        new Case("stale beside unknown entries", NEW, header -> header + ",extra=1", BODY, NEW, T + 9_999,
                Verdict.TIMESTAMP_TOO_OLD));

    @Test
    void everyCaseGetsItsVerdictFromBothSchemes() {
        for (SignatureScheme scheme : Schemes.all()) {
            for (Case c : CASES) {
                String header = c.headerChange().apply(scheme.sign(BODY, c.signWith(), T));
                Verdict actual = scheme.verify(c.delivered(), header, c.accept(), c.now(), TOLERANCE);
                assertEquals(c.expected(), actual, scheme.name() + ": " + c.label());
            }
        }
    }

    /** The expected texts were worked out with Python's hmac module, not with this repo's Java code. */
    @Test
    void signWritesTheTimestampAndOneV1EntryPerSecretInTheOrderGiven() {
        String hexOld = "8ee5fb8856fd7596394db56b317023be1e5bc15c00182c27ef783390b67290be";
        String hexNew = "cf38b1f535c510e5e2840035324a759a2ea6cae1ee4b96343f9fd72f54cf9feb";
        String base64Old = "juX7iFb9dZY5TbVrMXAjvh5bwVwAGCwn73gzkLZykL4";
        String base64New = "zzix9TXFEOXihAA1Mkp1mi6myuHuS5Y0P5/XL1TPn+s";
        SignatureScheme hex = Schemes.byName("timestamped-hex");
        SignatureScheme base64 = Schemes.byName("timestamped-base64");
        assertEquals("t=" + T + ",v1=" + hexOld + ",v1=" + hexNew, hex.sign(BODY, BOTH, T));
        assertEquals("t=" + T + ",v1=" + base64Old + ",v1=" + base64New, base64.sign(BODY, BOTH, T));
        assertEquals("t=7", hex.sign(BODY, List.of(), 7L));
        // An empty body is still a body: the signed text is then the timestamp and the dot.
        assertEquals(Verdict.VALID, base64.verify(new byte[0], base64.sign(new byte[0], NEW, T), NEW, T, TOLERANCE));
    }

    @Test
    void oneSchemeDoesNotAcceptTheOtherSchemesSignatureOrAnotherSpellingOfItsOwn() {
        SignatureScheme hex = Schemes.byName("timestamped-hex");
        SignatureScheme base64 = Schemes.byName("timestamped-base64");
        String hexHeader = hex.sign(BODY, NEW, T);
        String base64Header = base64.sign(BODY, NEW, T);
        assertEquals(Verdict.NO_MATCHING_SIGNATURE, base64.verify(BODY, hexHeader, NEW, T, TOLERANCE));
        assertEquals(Verdict.NO_MATCHING_SIGNATURE, hex.verify(BODY, base64Header, NEW, T, TOLERANCE));
        String upperCase = "t=" + T + ",v1=" + hexHeader.substring(hexHeader.indexOf("v1=") + 3).toUpperCase();
        assertEquals(Verdict.NO_MATCHING_SIGNATURE, hex.verify(BODY, upperCase, NEW, T, TOLERANCE));
        assertEquals(Verdict.NO_MATCHING_SIGNATURE, base64.verify(BODY, base64Header + "=", NEW, T, TOLERANCE));
    }

    @Test
    void theSchemesHaveTheFixedNamesAndOneGenericHeaderName() {
        assertEquals(List.of("timestamped-hex", "timestamped-base64"),
                Schemes.all().stream().map(SignatureScheme::name).toList());
        for (SignatureScheme scheme : Schemes.all()) {
            assertEquals("X-Lab-Signature", scheme.headerName());
            assertEquals(scheme.getClass(), Schemes.byName(scheme.name()).getClass());
        }
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Schemes.byName("sha1"));
        assertEquals("unknown scheme: sha1", e.getMessage());
    }

    /** The key and data are test case 2 of RFC 4231, with the HMAC-SHA-256 value printed there. */
    @Test
    void hmacGivesThePublishedAnswerAndTheCompareIsTheConstantTimeOne() throws IOException {
        byte[] code = Hmac.sha256(ascii("Jefe"), ascii("what do ya want for nothing?"));
        String published = "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843";
        assertEquals(published, HexFormat.of().formatHex(code));
        assertThrows(IllegalArgumentException.class, () -> Hmac.sha256(new byte[0], BODY));

        assertTrue(Hmac.constantTimeEquals(ascii("abc"), ascii("abc")));
        assertTrue(Hmac.constantTimeEquals(new byte[0], new byte[0]));
        assertFalse(Hmac.constantTimeEquals(ascii("abc"), ascii("abd")));
        assertFalse(Hmac.constantTimeEquals(ascii("abc"), ascii("abcd")));
        assertFalse(Hmac.constantTimeEquals(ascii("abc"), new byte[0]));
        // Timing cannot be asserted in a unit test, so the sources are checked for the JDK call instead: Hmac uses
        // it, and the scheme compares signatures through Hmac and not with equals (review of 2026-11-22).
        String source = Files.readString(Path.of("src/main/java/lab/sig/Hmac.java"), StandardCharsets.UTF_8);
        assertTrue(source.contains("return MessageDigest.isEqual(a, b);"));
        String scheme = Files.readString(Path.of("src/main/java/lab/sig/TimestampedHexScheme.java"));
        assertTrue(scheme.contains("Hmac.constantTimeEquals(") && !scheme.contains(".equals(candidate"), scheme);
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
