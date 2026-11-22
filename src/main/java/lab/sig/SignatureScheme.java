package lab.sig;

import java.util.List;

/** One way of signing a delivery. Implementations are pure functions: no clock, no state, no input or output. */
public interface SignatureScheme {

    /** The name used on the command line and in the vector file. */
    String name();

    /** The HTTP header that carries the signature. Other classes ask the scheme and do not spell the name. */
    String headerName();

    /** Builds the header value for a body: the timestamp and one v1 entry per secret, in the order given. */
    String sign(byte[] rawBody, List<String> secrets, long timestamp);

    /** Judges a delivery. A null header value means that no header was sent. Times are in epoch seconds. */
    Verdict verify(byte[] rawBody, String headerValue, List<String> acceptedSecrets, long now, long toleranceSec);
}
