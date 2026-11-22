package lab.json;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A strict reader and writer for flat JSON objects only: one object whose values are strings, whole numbers,
 * true, false or null. It is not a general JSON parser. Anything else is rejected with a FlatJsonException.
 *
 * <p>The reader decodes the bytes as UTF-8 first and then walks the text once with a cursor ({@code pos}).
 * White space (space, tab, line feed, carriage return) is allowed between tokens and nowhere else.
 */
public final class FlatJson {

    private final String text;
    private int pos;

    private FlatJson(String text) {
        this.text = text;
    }

    /** Reads one flat object. The map keeps the input's key order. Values are String, Long, Boolean or null. */
    public static Map<String, Object> parse(byte[] utf8) {
        return new FlatJson(decodeUtf8(utf8)).readObject();
    }

    /** Writes a compact object, keys in the map's own order. The output is ASCII only. */
    public static byte[] write(Map<String, Object> fields) {
        StringBuilder sb = new StringBuilder("{");
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            sb.append(sb.length() > 1 ? "," : "");
            appendString(sb, entry.getKey());
            sb.append(':');
            Object value = entry.getValue();
            if (value instanceof String s) {
                appendString(sb, s);
            } else if (value == null || value instanceof Long || value instanceof Boolean) {
                sb.append(value);
            } else {
                throw new IllegalArgumentException("unsupported value type for key " + entry.getKey());
            }
        }
        return sb.append('}').toString().getBytes(StandardCharsets.US_ASCII);
    }

    /** One rule for strings: a character that is not plain printable ASCII is written as a unicode escape. */
    private static void appendString(StringBuilder sb, String s) {
        sb.append('"');
        for (char c : s.toCharArray()) {
            boolean plain = c >= 0x20 && c <= 0x7e && c != '"' && c != '\\';
            sb.append(plain ? String.valueOf(c) : String.format(Locale.ROOT, "\\u%04x", (int) c));
        }
        sb.append('"');
    }

    /** A new decoder reports bad input instead of replacing it, which is what a strict reader needs. */
    private static String decodeUtf8(byte[] utf8) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder();
        CharBuffer out = CharBuffer.allocate(utf8.length);
        boolean bad = decoder.decode(ByteBuffer.wrap(utf8), out, true).isError();
        check(!bad, "invalid UTF-8", out.position());
        return out.flip().toString();
    }

    private Map<String, Object> readObject() {
        check(!text.startsWith("\ufeff"), "byte order mark", 0);
        Map<String, Object> fields = new LinkedHashMap<>();
        expect('{');
        if (!take('}')) {
            readMembers(fields);
            expect('}');
        }
        skipWhiteSpace();
        check(pos == text.length(), "trailing data", pos);
        return fields;
    }

    /** Reads "key": value pairs separated by commas, and stops in front of the closing brace. */
    private void readMembers(Map<String, Object> fields) {
        do {
            String key = readString();
            check(!fields.containsKey(key), "duplicate key", pos);
            expect(':');
            fields.put(key, readValue());
        } while (take(','));
    }

    private Object readValue() {
        skipWhiteSpace();
        return switch (peek()) {
            case '"' -> readString();
            case 't' -> readWord("true", Boolean.TRUE);
            case 'f' -> readWord("false", Boolean.FALSE);
            case 'n' -> readWord("null", null);
            case '{', '[' -> throw new FlatJsonException("nested object or array", pos);
            default -> readNumber();
        };
    }

    private Object readWord(String word, Object value) {
        check(text.startsWith(word, pos), "unexpected character", pos);
        pos += word.length();
        return value;
    }

    /** Takes every character a JSON number could hold, then accepts only a whole number in its plain form. */
    private Long readNumber() {
        int start = pos;
        while (pos < text.length() && "+-.eE0123456789".indexOf(text.charAt(pos)) >= 0) {
            pos++;
        }
        String token = text.substring(start, pos);
        boolean plain = token.matches("-?(0|[1-9][0-9]*)");
        check(plain, "expected a string, true, false, null or a plain whole number", start);
        try {
            return Long.valueOf(token);
        } catch (NumberFormatException e) {
            throw new FlatJsonException("number beyond the long range", start);
        }
    }

    private String readString() {
        expect('"');
        StringBuilder sb = new StringBuilder();
        while (peek() != '"') {
            char c = text.charAt(pos);
            check(c >= 0x20, "raw control character", pos);
            if (c == '\\') {
                sb.append(readEscape());
            } else {
                sb.append(c);
                pos++;
            }
        }
        pos++;
        // Half of a surrogate pair with no partner cannot be written as UTF-8, so the encoder says no to it.
        check(StandardCharsets.UTF_8.newEncoder().canEncode(sb), "unpaired surrogate", pos);
        return sb.toString();
    }

    /** Reads one escape, starting at the backslash, and returns the character it stands for. */
    private char readEscape() {
        int start = pos;
        pos++;
        char c = peek();
        pos++;
        return switch (c) {
            case '"', '\\', '/' -> c;
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'u' -> readFourHexDigits(start);
            default -> throw new FlatJsonException("invalid escape", start);
        };
    }

    private char readFourHexDigits(int escapeStart) {
        String hex = text.substring(pos, Math.min(pos + 4, text.length()));
        check(hex.matches("[0-9a-fA-F]{4}"), "invalid escape", escapeStart);
        pos += 4;
        return (char) Integer.parseInt(hex, 16);
    }

    private char peek() {
        check(pos < text.length(), "unexpected end of input", pos);
        return text.charAt(pos);
    }

    /** Skips white space, then steps over the wanted character if it is next. */
    private boolean take(char wanted) {
        skipWhiteSpace();
        if (pos == text.length() || text.charAt(pos) != wanted) {
            return false;
        }
        pos++;
        return true;
    }

    private void expect(char wanted) {
        check(take(wanted), "expected " + wanted, pos);
    }

    private void skipWhiteSpace() {
        while (pos < text.length() && " \t\n\r".indexOf(text.charAt(pos)) >= 0) {
            pos++;
        }
    }

    private static void check(boolean ok, String message, int position) {
        if (!ok) {
            throw new FlatJsonException(message, position);
        }
    }
}
