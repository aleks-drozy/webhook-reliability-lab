package lab.check;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lab.event.Event;
import lab.event.EventCodec;
import lab.receiver.Delivery;
import lab.receiver.Receiver;
import lab.receiver.ReceiverConfig;
import lab.sender.Secrets;
import lab.sig.SignatureScheme;

/** Runs one receiver check, and holds what the checks share: the verdict rule and how deliveries are built. */
public final class Checks {

    /** The clock of the rule checks stands still at this time, in epoch seconds. */
    static final long NOW = 1_800_000_000L;

    private Checks() {
    }

    /** Runs one check. An exception thrown by the factory or by the receiver gives ERROR, not FAIL. */
    public static CheckResult run(Check check, ReceiverFactory factory) {
        try {
            return check.body().apply(factory);
        } catch (RuntimeException e) {
            return new CheckResult(Status.ERROR, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** PASS when no problem was found and FAIL otherwise. The message counts the problems and names up to three. */
    static CheckResult verdict(List<String> problems, int total, String what) {
        String shown = String.join("; ", problems.subList(0, Math.min(3, problems.size())));
        String message = problems.size() + " of " + total + " " + what + (problems.isEmpty() ? "" : ": " + shown);
        return new CheckResult(problems.isEmpty() ? Status.PASS : Status.FAIL, message);
    }

    /** A delivery with this header value under the scheme's header name. A null value means no header at all. */
    static Delivery delivery(SignatureScheme scheme, byte[] body, String header) {
        String name = scheme.headerName().toLowerCase(Locale.ROOT);
        return new Delivery(body, header == null ? Map.of() : Map.of(name, header));
    }

    /**
     * What the rule checks sign with: the scheme, the secrets and the tolerance of the example config. A receiver
     * is set up to accept the current and the previous secret, as while a secret is rolled, on a clock at NOW.
     */
    record Setup(SignatureScheme scheme, Secrets secrets, long tolerance) {

        static Setup load() {
            Secrets.Config config = Secrets.load(Path.of(Secrets.EXAMPLE_FILE));
            return new Setup(config.scheme(), config.secrets(), config.toleranceSec());
        }

        Receiver receiver(ReceiverFactory factory) {
            List<String> accepted = List.of(secrets.current(), secrets.previous());
            return factory.create(new ReceiverConfig(scheme, accepted, tolerance, () -> NOW));
        }

        /** The header for a body signed with the current secret at NOW. */
        String header(byte[] body) {
            return scheme.sign(body, List.of(secrets.current()), NOW);
        }

        Delivery signed(Event event) {
            return signed(EventCodec.encode(event));
        }

        Delivery signed(byte[] body) {
            return withHeader(body, header(body));
        }

        Delivery signed(byte[] body, long timestamp, String... signWith) {
            return withHeader(body, scheme.sign(body, List.of(signWith), timestamp));
        }

        Delivery withHeader(byte[] body, String header) {
            return delivery(scheme, body, header);
        }
    }
}
