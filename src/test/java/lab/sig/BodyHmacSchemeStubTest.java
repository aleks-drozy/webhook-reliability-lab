package lab.sig;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * Drill 1, kept skipped: a third scheme whose header is "sha256=" followed by the lowercase hex HMAC-SHA256 of the
 * raw body alone. There is no timestamp, so this scheme cannot reject a stale replay.
 */
class BodyHmacSchemeStubTest {

    // Three vectors to write the test against. The key is the UTF-8 bytes of the secret (plan point P5).
    //
    // 1. secret demo-secret-not-real-0001
    //    body   {"id":"evt_drill_1","type":"order.paid","object_id":"ord_drill","note_id":null,"created":1800000000}
    //    header sha256=7a8d27ac8012bd00866d720739a0ef42331560008fd0219c3cba4d57b7087766
    //    expect VALID
    //
    // 2. secret demo-secret-not-real-0001
    //    body   the body of vector 1 with "created":1800000001, a tampered body
    //    header the header of vector 1 (the HMAC of this body would be
    //           sha256=dd01574eaf0f8cbe92701632192f2ac8ba28cc174e2bb305215aa35b3229fc51)
    //    expect NO_MATCHING_SIGNATURE
    //
    // 3. secret demo-secret-not-real-0001
    //    body   the body of vector 1
    //    header sha256=9492d260116cb9961f8e3ca4902a2d122873861978b3e1f9fd330bba4a5cd303, signed with the wrong
    //           secret demo-secret-not-real-9999
    //    expect NO_MATCHING_SIGNATURE

    @Test
    @Disabled("Left for Alex to write by hand: a body-only sha256=hex scheme. See CHEAT_SHEET.md, drill 1.")
    void bodyOnlySchemeVerifiesTheThreeVectors() {
    }
}
