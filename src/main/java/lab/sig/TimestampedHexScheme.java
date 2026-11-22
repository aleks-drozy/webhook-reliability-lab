package lab.sig;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;

/**
 * Signs the text "timestamp.body" with HMAC-SHA256 and writes each signature as lowercase hex in a v1 entry.
 * Several v1 entries are accepted, which is what a sender produces while a secret is being rolled.
 * The body is used as the raw bytes that arrived. It is not parsed here.
 */
public class TimestampedHexScheme implements SignatureScheme {

    /** A generic lab name. The header names that providers use are listed in SCHEMES.md only. */
    public static final String HEADER_NAME = "X-Lab-Signature";

    @Override
    public String name() {
        return "timestamped-hex";
    }

    @Override
    public String headerName() {
        return HEADER_NAME;
    }

    @Override
    public String sign(byte[] rawBody, List<String> secrets, long timestamp) {
        StringBuilder header = new StringBuilder("t=").append(timestamp);
        for (String secret : secrets) {
            header.append(",v1=").append(signature(rawBody, secret, timestamp));
        }
        return header.toString();
    }

    /**
     * The order of the checks is fixed: header present, header well formed, a signature matches, and only
     * then the age of the timestamp. A timestamp exactly at the edge of the tolerance is still valid.
     */
    @Override
    public Verdict verify(byte[] rawBody, String headerValue, List<String> acceptedSecrets, long now,
            long toleranceSec) {
        if (headerValue == null) {
            return Verdict.MISSING_HEADER;
        }
        SignatureHeader.Parsed header = SignatureHeader.parse(headerValue);
        if (header.malformed()) {
            return Verdict.MALFORMED_HEADER;
        }
        if (!anySignatureMatches(rawBody, header, acceptedSecrets)) {
            return Verdict.NO_MATCHING_SIGNATURE;
        }
        if (now - header.t() > toleranceSec) {
            return Verdict.TIMESTAMP_TOO_OLD;
        }
        if (header.t() - now > toleranceSec) {
            return Verdict.TIMESTAMP_IN_FUTURE;
        }
        return Verdict.VALID;
    }

    /** How the 32 bytes of the code are written as text. The Base64 scheme changes only this step. */
    protected String encode(byte[] code) {
        return HexFormat.of().formatHex(code);
    }

    /** True when any v1 entry equals the signature that any accepted secret gives for this body and timestamp. */
    private boolean anySignatureMatches(byte[] rawBody, SignatureHeader.Parsed header, List<String> secrets) {
        for (String secret : secrets) {
            byte[] expected = signature(rawBody, secret, header.t()).getBytes(StandardCharsets.UTF_8);
            for (String candidate : header.v1()) {
                if (Hmac.constantTimeEquals(expected, candidate.getBytes(StandardCharsets.UTF_8))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The key is the UTF-8 bytes of the secret. The signed bytes are the timestamp, a dot, then the body. */
    private String signature(byte[] rawBody, String secret, long timestamp) {
        byte[] prefix = (timestamp + ".").getBytes(StandardCharsets.US_ASCII);
        byte[] payload = new byte[prefix.length + rawBody.length];
        System.arraycopy(prefix, 0, payload, 0, prefix.length);
        System.arraycopy(rawBody, 0, payload, prefix.length, rawBody.length);
        return encode(Hmac.sha256(secret.getBytes(StandardCharsets.UTF_8), payload));
    }
}
