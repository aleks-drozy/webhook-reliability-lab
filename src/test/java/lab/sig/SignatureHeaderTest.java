package lab.sig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SignatureHeaderTest {

    /** Each row: the header, then the timestamp and the v1 list the parser must give, written as "5 [ab, cd]". */
    private static final String[][] WELL_FORMED = {
        {"t=5,v1=ab", "5 [ab]"},
        {"v1=ab,t=5", "5 [ab]"},
        {"t=5,v1=ab,v1=cd", "5 [ab, cd]"},
        {"t=5,v1=ab,v1=ab", "5 [ab, ab]"},
        {"t=0,v1=a=b", "0 [a=b]"},
        {"t=999999999999999999,v1=ab", "999999999999999999 [ab]"},
        // No v1 entry is not malformed. The header just has nothing that can match.
        {"t=5", "5 []"},
        {"t=5,v0=ab", "5 []"},
        // Unknown entries are ignored whatever they hold, an empty value and an empty key included.
        {"t=5,v0=zz,v1=ab,extra=1,note=,=x", "5 [ab]"},
        // Nothing is trimmed and keys are matched exactly.
        {"t=5, v1=ab", "5 []"},
        {"t=5,V1=ab", "5 []"},
        {"t=5,v1= ab", "5 [ ab]"},
    };

    private static final String[] MALFORMED = {
        "",
        " ",
        "v1=ab",
        "t=5,t=5,v1=ab",
        "t=5,v1=ab,t=6",
        "t=,v1=ab",
        "t=5,v1=",
        "t=5,v1=ab,v1=",
        "t=soon,v1=ab",
        "t=-5,v1=ab",
        "t=+5,v1=ab",
        "t=05,v1=ab",
        "t=1.5,v1=ab",
        "t=1e3,v1=ab",
        "t=1000000000000000000,v1=ab",
        // An Arabic-Indic digit five is a digit to Character.isDigit, and is not accepted here.
        "t=\u0665,v1=ab",
        "t=5,v1=ab,",
        "t=5,,v1=ab",
        "t=5,broken,v1=ab",
        "t=5;v1=ab",
        "t= 5,v1=ab",
        "t=5 ,v1=ab",
        " t=5,v1=ab",
        "T=5,v1=ab",
    };

    @Test
    void aWellFormedHeaderGivesItsTimestampAndEveryV1EntryInOrder() {
        for (String[] row : WELL_FORMED) {
            SignatureHeader.Parsed parsed = SignatureHeader.parse(row[0]);
            assertFalse(parsed.malformed(), row[0]);
            assertEquals(row[1], parsed.t() + " " + parsed.v1(), row[0]);
        }
    }

    @Test
    void aMalformedHeaderIsFlaggedAndCarriesNoTimestampAndNoSignature() {
        for (String header : MALFORMED) {
            SignatureHeader.Parsed parsed = SignatureHeader.parse(header);
            assertTrue(parsed.malformed(), "[" + header + "]");
            assertEquals(0L, parsed.t(), header);
            assertEquals(List.of(), parsed.v1(), header);
        }
        assertTrue(SignatureHeader.parse(null).malformed());
    }
}
