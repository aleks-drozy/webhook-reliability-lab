package lab.receiver;

/** What a receiver decided to do with one delivery. It is for people to read: no check is based on it. */
public enum Outcome {
    ACCEPTED,
    DUPLICATE_NOOP,
    IGNORED_UNKNOWN_TYPE,
    REJECTED
}
