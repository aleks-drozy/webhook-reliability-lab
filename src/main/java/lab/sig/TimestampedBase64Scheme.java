package lab.sig;

import java.util.Base64;

/**
 * The same header and the same signed text as the hex scheme. Only the last step differs: each signature is
 * written as Base64 with the standard alphabet (plus and slash) and without the padding characters.
 */
public final class TimestampedBase64Scheme extends TimestampedHexScheme {

    @Override
    public String name() {
        return "timestamped-base64";
    }

    @Override
    protected String encode(byte[] code) {
        return Base64.getEncoder().withoutPadding().encodeToString(code);
    }
}
