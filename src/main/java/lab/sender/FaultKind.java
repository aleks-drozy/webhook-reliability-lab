package lab.sender;

/**
 * The faults the seeded sender injects, one per row of the fault table in the spec and in the table's order.
 * Each kind has the response class a correct receiver gives it and a label for the fault matrix. A duplicate
 * inside the tolerance is acknowledged and a stale replay outside it is rejected, so they are two kinds.
 */
public enum FaultKind {
    VALID_FIRST(true, "valid, first delivery"),
    DUPLICATE_INSIDE_TOLERANCE(true, "duplicate id, inside the tolerance"),
    TWIN(true, "twin event"),
    REAL_REPEAT(true, "real repeat event (second note)"),
    OUT_OF_ORDER(true, "out of order"),
    RESPACED_BODY(true, "re-spaced body, validly signed"),
    ROLLED_SECRET(true, "rolled secret (signed with the old and the new secret)"),
    UNKNOWN_ENTRIES(true, "unknown header entries beside a valid v1"),
    STALE_REPLAY(false, "stale replay, outside the tolerance"),
    FUTURE_TIMESTAMP(false, "future timestamp"),
    TAMPERED_BODY(false, "tampered body"),
    WRONG_SECRET(false, "wrong secret"),
    V0_ONLY(false, "v0 entry only"),
    MISSING_OR_MALFORMED_HEADER(false, "missing or malformed header");

    private final boolean expectAccept;
    private final String label;

    FaultKind(boolean expectAccept, String label) {
        this.expectAccept = expectAccept;
        this.label = label;
    }

    /** True when a correct receiver acknowledges this kind (2xx), false when it rejects it (4xx). */
    public boolean expectAccept() {
        return expectAccept;
    }

    /** "2xx" or "4xx". */
    public String expectedClass() {
        return expectAccept ? "2xx" : "4xx";
    }

    /** The row label of the fault table. */
    public String label() {
        return label;
    }
}
