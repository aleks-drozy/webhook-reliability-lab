package lab.idem;

/** The response an operation gave: an HTTP status and a body. A saved one is replayed exactly as it was. */
public record StoredResponse(int status, String body) {
}
