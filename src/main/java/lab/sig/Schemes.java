package lab.sig;

import java.util.List;

/** The list of signature schemes the lab knows, and a lookup by name. */
public final class Schemes {

    private Schemes() {
    }

    public static List<SignatureScheme> all() {
        return List.of(new TimestampedHexScheme(), new TimestampedBase64Scheme());
    }

    /** Throws IllegalArgumentException for a name that is not in the list, with the name in the message. */
    public static SignatureScheme byName(String name) {
        for (SignatureScheme scheme : all()) {
            if (scheme.name().equals(name)) {
                return scheme;
            }
        }
        throw new IllegalArgumentException("unknown scheme: " + name);
    }
}
