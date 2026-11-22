package lab.receiver;

/** The answer to one delivery: the HTTP status, what was decided, and a short reason for a person to read. */
public record Decision(int status, Outcome outcome, String reason) {
}
