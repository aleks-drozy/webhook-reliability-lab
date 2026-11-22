package lab.receiver;

import java.util.List;
import java.util.function.LongSupplier;
import lab.sig.SignatureScheme;

/**
 * What a receiver is set up with: the signature scheme, the secrets it accepts (more than one while a secret
 * is being rolled), how far a timestamp may be from the clock in seconds, and the clock in epoch seconds.
 */
public record ReceiverConfig(SignatureScheme scheme, List<String> acceptedSecrets, long toleranceSec,
        LongSupplier now) {
}
