package lab.idem;

import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lab.sig.Hmac;

/**
 * The lab's idempotency key store, held in memory.
 *
 * <p>For each key it keeps the SHA-256 fingerprint of the request bytes and, once the operation has finished,
 * its response and the time it was saved. While the operation runs, the key holds a marker: an entry with no
 * response yet. The operation runs outside the lock, so a second call with the same key is answered at once
 * with a conflict instead of waiting.
 *
 * <p>A saved key has expired when {@code now - savedAt >= ttlSec}. Expiry at exactly the limit is this lab's
 * choice (plan point P15). A replay does not move the saved time. A marker does not expire.
 */
public final class IdempotencyStore implements Idempotency {

    /** What is kept for one key. A null response means the operation is still running. */
    private record Entry(String fingerprint, StoredResponse response, long savedAt) {
    }

    private final LongSupplier now;
    private final long ttlSec;
    private final Map<String, Entry> entries = new HashMap<>();

    /** The clock gives epoch seconds. Keys expire ttlSec seconds after they were saved. */
    public IdempotencyStore(LongSupplier now, long ttlSec) {
        this.now = now;
        this.ttlSec = ttlSec;
    }

    @Override
    public IdemResult execute(String key, byte[] request, Predicate<byte[]> valid,
            Supplier<StoredResponse> operation) {
        if (!valid.test(request)) {
            return new IdemResult(IdemOutcome.VALIDATION_NOT_SAVED, null);
        }
        String fingerprint = fingerprint(request);
        synchronized (this) {
            Entry saved = unexpiredEntry(key);
            if (saved != null) {
                return answerFrom(saved, fingerprint);
            }
            entries.put(key, new Entry(fingerprint, null, 0L));
        }
        StoredResponse response = null;
        try {
            response = Objects.requireNonNull(operation.get(), "the operation returned no response");
        } finally {
            // Nothing is saved when the operation threw, an Error included, so the same key can be used again.
            if (response == null) {
                synchronized (this) {
                    entries.remove(key);
                }
            }
        }
        synchronized (this) {
            entries.put(key, new Entry(fingerprint, response, now.getAsLong()));
        }
        return new IdemResult(IdemOutcome.EXECUTED, response);
    }

    /** The entry for the key, or null. A saved entry that has expired is removed first. */
    private Entry unexpiredEntry(String key) {
        Entry entry = entries.get(key);
        if (entry != null && entry.response() != null && now.getAsLong() - entry.savedAt() >= ttlSec) {
            entries.remove(key);
            return null;
        }
        return entry;
    }

    /** The answer for a key that is in the store: still running, saved for another request, or saved. */
    private static IdemResult answerFrom(Entry saved, String fingerprint) {
        if (saved.response() == null) {
            return new IdemResult(IdemOutcome.IN_PROGRESS_CONFLICT, null);
        }
        if (!saved.fingerprint().equals(fingerprint)) {
            return new IdemResult(IdemOutcome.MISMATCH_ERROR, null);
        }
        return new IdemResult(IdemOutcome.REPLAYED, saved.response());
    }

    /** The SHA-256 of the request bytes, as lowercase hex. */
    private static String fingerprint(byte[] request) {
        return HexFormat.of().formatHex(Hmac.newSha256Digest().digest(request));
    }
}
