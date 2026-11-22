package lab.http;

/** One probe case: its name, the status class a correct receiver answers (2xx or 4xx), the status and the verdict. */
public record ProbeRow(String caseName, String expectedClass, int actualStatus, boolean pass) {
}
