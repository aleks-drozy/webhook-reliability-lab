package lab.sig;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads a signature header of the form t=1800000000,v1=aaaa,v1=bbbb.
 *
 * <p>Entries are separated by commas and each entry is key=value, split at the first equals sign. The t entry
 * is the timestamp. Every v1 entry is a signature. Any other key (v0 included) is ignored. Nothing is trimmed
 * and keys are matched exactly, so an entry written as " v1=..." is an unknown entry.
 *
 * <p>The header is malformed when an entry has no equals sign, when there is not exactly one t entry, when the
 * timestamp is not a plain whole number of seconds, or when a v1 entry is empty. A header with no v1 entry at
 * all is not malformed: it simply carries no signature that can match.
 */
public final class SignatureHeader {

    /** The parts of a header. When malformed is true, t is 0 and v1 is empty. */
    public record Parsed(long t, List<String> v1, boolean malformed) {
    }

    private static final Parsed MALFORMED = new Parsed(0L, List.of(), true);

    /** Digits only, no sign, no leading zero, at most 18 digits so the value always fits in a long. */
    private static final Pattern TIMESTAMP = Pattern.compile("0|[1-9][0-9]{0,17}");

    private SignatureHeader() {
    }

    public static Parsed parse(String header) {
        if (header == null) {
            return MALFORMED;
        }
        String timestamp = null;
        List<String> v1 = new ArrayList<>();
        // The limit -1 keeps empty entries, so a trailing comma is seen as an entry with no equals sign.
        for (String entry : header.split(",", -1)) {
            int equalsAt = entry.indexOf('=');
            if (equalsAt < 0) {
                return MALFORMED;
            }
            String key = entry.substring(0, equalsAt);
            String value = entry.substring(equalsAt + 1);
            if (key.equals("t")) {
                if (timestamp != null) {
                    return MALFORMED;
                }
                timestamp = value;
            } else if (key.equals("v1")) {
                if (value.isEmpty()) {
                    return MALFORMED;
                }
                v1.add(value);
            }
        }
        if (timestamp == null || !TIMESTAMP.matcher(timestamp).matches()) {
            return MALFORMED;
        }
        return new Parsed(Long.parseLong(timestamp), List.copyOf(v1), false);
    }
}
