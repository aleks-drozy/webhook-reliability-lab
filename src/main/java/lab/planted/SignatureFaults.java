package lab.planted;

import java.util.List;
import java.util.Locale;
import lab.check.ReceiverFactory;
import lab.event.EventCodec;
import lab.receiver.Delivery;
import lab.receiver.ReceiverConfig;
import lab.receiver.ReferenceReceiver;
import lab.sig.SignatureHeader;
import lab.sig.Verdict;

/**
 * Receivers broken on purpose in the signature step. Each one is its own anonymous subclass of the reference
 * receiver that replaces the verify step only, so it holds one fault and keeps every other step. They were written
 * after the checks were frozen (tag order), by a separate agent that worked in a copy of the repo without the
 * checks, the tests and the vectors (DECISIONS.md T1). The full description of each is in planted/REGISTER.csv.
 */
final class SignatureFaults {

    private SignatureFaults() {
    }

    static List<Planted> receivers() {
        return List.of(
                // P01. Skips signature verification: every delivery is treated as correctly signed.
                planted("P01-no-signature-check", "skips signature verification", c -> new ReferenceReceiver(c) {
                    @Override
                    protected Verdict verify(Delivery delivery) {
                        return Verdict.VALID;
                    }
                }),
                // P02. Parses the body, writes it out again and checks the signature over those bytes in place of
                // the raw bytes that arrived. A body that cannot be parsed is rejected.
                planted("P02-reserialised-body", "verifies a re-serialised body", c -> new ReferenceReceiver(c) {
                    @Override
                    protected Verdict verify(Delivery delivery) {
                        try {
                            byte[] rewritten = EventCodec.encode(parse(delivery.body()));
                            return super.verify(new Delivery(rewritten, delivery.headers()));
                        } catch (IllegalArgumentException e) {
                            return Verdict.NO_MATCHING_SIGNATURE;
                        }
                    }
                }),
                // P03. No timestamp tolerance: a correctly signed delivery is accepted however old or new it is.
                planted("P03-no-timestamp-check", "no timestamp tolerance check", c -> new ReferenceReceiver(c) {
                    @Override
                    protected Verdict verify(Delivery delivery) {
                        Verdict verdict = super.verify(delivery);
                        boolean timing = verdict == Verdict.TIMESTAMP_TOO_OLD || verdict == Verdict.TIMESTAMP_IN_FUTURE;
                        return timing ? Verdict.VALID : verdict;
                    }
                }),
                // P04. Compares only the first v1 entry of the header with the accepted secrets.
                planted("P04-first-v1-only", "checks the first v1 entry only", c -> new ReferenceReceiver(c) {
                    @Override
                    protected Verdict verify(Delivery delivery) {
                        SignatureHeader.Parsed parsed = SignatureHeader.parse(header(config(), delivery));
                        if (parsed.malformed() || parsed.v1().isEmpty()) {
                            return super.verify(delivery);
                        }
                        return verifyWith(config(), delivery, "t=" + parsed.t() + ",v1=" + parsed.v1().get(0));
                    }
                }),
                // P05. Trusts a v0 entry: every v0 entry of the header is read as if it were a v1 signature.
                planted("P05-trusts-v0", "trusts a v0 entry", c -> new ReferenceReceiver(c) {
                    @Override
                    protected Verdict verify(Delivery delivery) {
                        String header = header(config(), delivery);
                        String v0AsV1 = header == null ? null : header.replaceAll("(^|,)v0=", "$1v1=");
                        return verifyWith(config(), delivery, v0AsV1);
                    }
                }),
                // P06. Checks the signature only when a signature header is present, so a delivery with no
                // header at all is accepted. A header that is present is checked as the reference checks it.
                planted("P06-missing-header-passes", "accepts a missing header", c -> new ReferenceReceiver(c) {
                    @Override
                    protected Verdict verify(Delivery delivery) {
                        Verdict verdict = super.verify(delivery);
                        return verdict == Verdict.MISSING_HEADER ? Verdict.VALID : verdict;
                    }
                }));
    }

    private static Planted planted(String id, String description, ReceiverFactory factory) {
        return new Planted(id, description, "separate-copy", factory);
    }

    /** The signature header value as it arrived, or null when there is none. */
    private static String header(ReceiverConfig config, Delivery delivery) {
        return delivery.headers().get(config.scheme().headerName().toLowerCase(Locale.ROOT));
    }

    /** The scheme's own verify on the body that arrived, with a header value chosen by the caller. */
    private static Verdict verifyWith(ReceiverConfig config, Delivery delivery, String header) {
        return config.scheme().verify(delivery.body(), header, config.acceptedSecrets(), config.now().getAsLong(),
                config.toleranceSec());
    }
}
