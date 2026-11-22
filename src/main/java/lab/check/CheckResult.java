package lab.check;

/** The status of one check run and a short ASCII message that says what was seen. */
public record CheckResult(Status status, String message) {
}
