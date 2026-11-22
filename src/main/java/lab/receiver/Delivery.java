package lab.receiver;

import java.util.Map;

/**
 * One HTTP request as a receiver sees it: the raw body bytes and the headers. Header names are lower case,
 * so whoever builds a Delivery lower-cases them first. The body is kept as bytes because the signature is
 * checked on exactly what arrived.
 */
public record Delivery(byte[] body, Map<String, String> headers) {
}
