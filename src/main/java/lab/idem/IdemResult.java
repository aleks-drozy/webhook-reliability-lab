package lab.idem;

/** The outcome of one call, and the response for EXECUTED and REPLAYED. The response is null otherwise. */
public record IdemResult(IdemOutcome outcome, StoredResponse response) {
}
