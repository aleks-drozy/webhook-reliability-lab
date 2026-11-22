package lab.idem;

import java.util.function.Predicate;
import java.util.function.Supplier;

/** An idempotency key store: it runs an operation at most once per key and request. */
public interface Idempotency {

    /**
     * Runs the operation for this key, or answers from what is saved under the key.
     *
     * @param key the idempotency key chosen by the caller
     * @param request the request bytes; the same key with different bytes is an error
     * @param valid the request validation; a request that fails it is not saved
     * @param operation the work to do; it runs at most once per saved key
     */
    IdemResult execute(String key, byte[] request, Predicate<byte[]> valid, Supplier<StoredResponse> operation);
}
