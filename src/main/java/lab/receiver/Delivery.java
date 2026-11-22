package lab.receiver;

import java.util.Map;

/**
 * One HTTP request as a receiver sees it: the raw body bytes and the headers. Header names are lower case,
 * so whoever builds a Delivery lower-cases them first. The body is kept as bytes because the signature is
 * checked on exactly what arrived.
 *
 * <p>The body is copied when the delivery is made and again each time it is read, and the headers are an
 * unmodifiable copy. The checks send one delivery to many receivers, so a receiver that changes what it got
 * cannot change what the next receiver gets.
 */
public record Delivery(byte[] body, Map<String, String> headers) {

    public Delivery {
        body = body.clone();
        headers = Map.copyOf(headers);
    }

    /** A copy of the body. */
    @Override
    public byte[] body() {
        return body.clone();
    }
}
