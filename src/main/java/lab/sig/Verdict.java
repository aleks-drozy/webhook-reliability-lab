package lab.sig;

/** The result of checking one delivery. When several things are wrong, verify returns the first in this order. */
public enum Verdict {
    VALID,
    MISSING_HEADER,
    MALFORMED_HEADER,
    NO_MATCHING_SIGNATURE,
    TIMESTAMP_TOO_OLD,
    TIMESTAMP_IN_FUTURE
}
