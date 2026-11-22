package lab.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FlatJsonTest {

    /** Each row: the JSON text, a key, and the value expected under that key. */
    private static final Object[][] ACCEPTED = {
        {"{\"a\":\"x\"}", "a", "x"},
        {" \t\r\n{ \"a\" :\n1 ,\t\"b\" : true } \n", "b", Boolean.TRUE},
        {"{\"a\":0}", "a", 0L},
        {"{\"a\":-0}", "a", 0L},
        {"{\"a\":9223372036854775807}", "a", Long.MAX_VALUE},
        {"{\"a\":-9223372036854775808}", "a", Long.MIN_VALUE},
        {"{\"a\":false}", "a", Boolean.FALSE},
        {"{\"a\":null}", "a", null},
        {"{\"\":\"\"}", "", ""},
        {"{\"a\":\"{[1.5e3]},:\"}", "a", "{[1.5e3]},:"},
        {"{\"a\":\"\\\"\\\\\\/\\b\\f\\n\\r\\t\"}", "a", "\"\\/\b\f\n\r\t"},
        // Unicode escapes with lower and upper case hex digits, and an escaped NUL.
        {"{\"a\":\"\\u00e9\\u00E9\\u0000\"}", "a", "\u00e9\u00e9\0"},
        // A surrogate pair written as two escapes is one character beyond U+FFFF.
        {"{\"a\":\"\\ud83d\\ude00\"}", "a", "\ud83d\ude00"},
        // The same characters as raw UTF-8 (two bytes and four bytes), in a key and in a value.
        {"{\"\u00e9\":\"\u00e9\ud83d\ude00\"}", "\u00e9", "\u00e9\ud83d\ude00"},
    };

    /** Each row: the input (text, or raw bytes), a part of the message, and the position reported. */
    private static final Object[][] REJECTED = {
        {"", "expected {", 0},
        {"[1]", "expected {", 0},
        {"{\"a\":{}}", "nested", 5},
        {"{\"a\":[]}", "nested", 5},
        {"{\"a\":1,\"a\":2}", "duplicate key", 10},
        // Keys are compared after unescaping, so an escaped "a" is still a duplicate.
        {"{\"a\":1,\"\\u0061\":2}", "duplicate key", 15},
        {"{\"a\":1} x", "trailing data", 8},
        {"{\"a\":1}{\"b\":2}", "trailing data", 7},
        {"\ufeff{\"a\":1}", "byte order mark", 0},
        {"{\"a\":1.5}", "plain whole number", 5},
        {"{\"a\":1e3}", "plain whole number", 5},
        {"{\"a\":1E3}", "plain whole number", 5},
        {"{\"a\":01}", "plain whole number", 5},
        {"{\"a\":-01}", "plain whole number", 5},
        {"{\"a\":-}", "plain whole number", 5},
        {"{\"a\":}", "plain whole number", 5},
        {"{\"a\":TRUE}", "plain whole number", 5},
        {"{\"a\":9223372036854775808}", "long range", 5},
        {"{\"a\":-9223372036854775809}", "long range", 5},
        {"{\"a\":nul}", "unexpected character", 5},
        {"{\"a\":truex}", "expected }", 9},
        {"{\"a\":\"\\x\"}", "invalid escape", 6},
        {"{\"a\":\"\\u12G4\"}", "invalid escape", 6},
        // A full-width digit nine is a digit in Unicode but not a JSON hex digit.
        {"{\"a\":\"\\u00e\uff19\"}", "invalid escape", 6},
        {"{\"a\":\"\\u12", "invalid escape", 6},
        {"{\"a\":\"\\ud83d\"}", "unpaired surrogate", 13},
        {"{\"a\":\"\\ude00\\ud83d\"}", "unpaired surrogate", 19},
        {"{\"a\":\"x\ny\"}", "raw control character", 7},
        {"{\"a\":\"\0\"}", "raw control character", 6},
        {"{\"a\":\"x", "end of input", 7},
        {"{\"a\":1,}", "expected \"", 7},
        {"{a:1}", "expected \"", 1},
        {"{\"a\" 1}", "expected :", 5},
        {"{\"a\":1", "expected }", 6},
        // A no-break space is not JSON white space.
        {"{\u00a0\"a\":1}", "expected \"", 1},
        // Invalid UTF-8: a lone continuation byte, an overlong NUL, a surrogate half as three bytes,
        // a two-byte character cut off by the end of the input, and a code point beyond U+10FFFF.
        {latin1("{\"a\":\"\u0080\"}"), "invalid UTF-8", 6},
        {latin1("{\"a\":\"\u00c0\u0080\"}"), "invalid UTF-8", 6},
        {latin1("{\"a\":\"\u00ed\u00a0\u0080\"}"), "invalid UTF-8", 6},
        {latin1("{\"a\":\"\u00c3"), "invalid UTF-8", 6},
        {latin1("{\"a\":\"\u00f4\u0090\u0080\u0080\"}"), "invalid UTF-8", 6},
        // The first bytes of a UTF-16 file.
        {latin1("\u00ff\u00fe{\0}\0"), "invalid UTF-8", 0},
    };

    @Test
    void acceptedInputsGiveTheExpectedValue() {
        for (Object[] row : ACCEPTED) {
            Map<String, Object> fields = FlatJson.parse(utf8(row[0]));
            assertTrue(fields.containsKey(row[1]), "key missing for " + row[0]);
            assertEquals(row[2], fields.get(row[1]), "value for " + row[0]);
        }
        assertEquals(Map.of(), FlatJson.parse(utf8(" { } ")));
        assertEquals(List.of("b", "a"), List.copyOf(FlatJson.parse(utf8("{\"b\":1,\"a\":2}")).keySet()));
    }

    @Test
    void rejectedInputsThrowWithTheReasonAndThePosition() {
        for (int i = 0; i < REJECTED.length; i++) {
            Object[] row = REJECTED[i];
            String label = "REJECTED row " + i + " (" + row[1] + ")";
            FlatJsonException e = assertThrows(FlatJsonException.class, () -> FlatJson.parse(utf8(row[0])), label);
            assertTrue(e.getMessage().contains((String) row[1]), label + " gave: " + e.getMessage());
            assertEquals(row[2], e.position(), label);
        }
    }

    @Test
    void writeIsCompactAsciiInInsertionOrderAndParsesBackToTheSameMap() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("z", "x\u00e9\n\"\\/");
        fields.put("a", Long.MIN_VALUE);
        fields.put("n", null);
        fields.put("t", Boolean.FALSE);
        fields.put("", "\ud83d\ude00\0\u007f");
        byte[] written = FlatJson.write(fields);
        String expected = "{\"z\":\"x\\u00e9\\u000a\\u0022\\u005c/\",\"a\":-9223372036854775808,\"n\":null,"
                + "\"t\":false,\"\":\"\\ud83d\\ude00\\u0000\\u007f\"}";
        assertEquals(expected, new String(written, StandardCharsets.US_ASCII));
        Map<String, Object> back = FlatJson.parse(written);
        assertEquals(fields, back);
        assertEquals(List.copyOf(fields.keySet()), List.copyOf(back.keySet()));
        // An Integer is not one of the value types, so it is refused and not written as if it were a Long.
        assertThrows(IllegalArgumentException.class, () -> FlatJson.write(Map.of("a", 1)));
    }

    private static byte[] utf8(Object input) {
        return input instanceof byte[] bytes ? bytes : ((String) input).getBytes(StandardCharsets.UTF_8);
    }

    /** ISO-8859-1 turns each character below 256 into the byte of the same value: a way to write raw bytes. */
    private static byte[] latin1(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }
}
