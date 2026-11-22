package lab.check;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import lab.receiver.Decision;
import lab.receiver.Delivery;
import lab.receiver.Outcome;
import lab.receiver.ReferenceReceiver;
import lab.sender.FaultKind;
import lab.sig.Schemes;
import lab.sig.SignatureScheme;
import lab.sig.Verdict;

class SeededInvariantsTest {

    private static final int SEEDS = 300;

    /** Each failure is listed with the scheme and the message, which starts with the seed. */
    @Test
    void theCorrectReceiverPassesI1ToI6For300SeedsUnderBothSchemes() {
        List<String> failures = new ArrayList<>();
        for (SignatureScheme scheme : Schemes.all()) {
            for (long seed = 0; seed < SEEDS; seed++) {
                RunResult result = LabRun.run(seed, scheme, ReferenceReceiver::new);
                String where = scheme.name() + " ";
                assertEquals(seed, result.seed());
                assertEquals(RunResult.INVARIANT_IDS, List.copyOf(result.invariants().keySet()));
                result.invariants().forEach((id, r) -> addIf(r.status() != Status.PASS, failures, where + id, r));
                for (FaultKind kind : FaultKind.values()) {
                    int sent = result.sent().get(kind);
                    addIf(sent == 0 || sent != result.asExpected().get(kind), failures, where + kind, result);
                }
            }
        }
        assertEquals(List.of(), failures);
    }

    @Test
    void theShortOverloadUsesTheSchemeFromTheExampleConfig() {
        for (long seed = 0; seed < 5; seed++) {
            RunResult viaConfig = LabRun.run(seed, ReferenceReceiver::new);
            RunResult named = LabRun.run(seed, Schemes.byName("timestamped-hex"), ReferenceReceiver::new);
            assertEquals(named, viaConfig);
            assertTrue(viaConfig.allPass(), viaConfig.toString());
        }
    }

    /**
     * Receivers broken on purpose, written here for this test only. Each FAIL message starts with the seed. The
     * last two came from the review of 2026-11-22 (DECISIONS.md W2 and W3): one answers a seen event id before
     * it checks anything, which only a stale replay of an accepted delivery shows, and one rejects a delivery but
     * queues it all the same, which I3 sees only because it drains before and after each delivery that must be
     * rejected.
     */
    @Test
    void brokenReceiversFailTheInvariantsTheirFaultBreaks() {
        Map<String, ReceiverFactory> broken = Map.of(
                "I1 I4", config -> new ReferenceReceiver(config) {
                    @Override
                    protected Verdict verify(Delivery delivery) {
                        return Verdict.VALID;
                    }
                },
                "I1 I3", config -> new ReferenceReceiver(config) {
                    @Override
                    protected Verdict verify(Delivery delivery) {
                        applyOne(parse(delivery.body()));
                        return super.verify(delivery);
                    }
                },
                "I1 I2 I6", config -> new ReferenceReceiver(config) {
                    @Override
                    public void drain() {
                    }
                },
                "I4", config -> new ReferenceReceiver(config) {
                    @Override
                    public Decision accept(Delivery delivery) {
                        boolean seen = isDuplicate(parse(delivery.body()));
                        return seen ? new Decision(200, Outcome.DUPLICATE_NOOP, "seen") : super.accept(delivery);
                    }
                },
                "I3 I1", config -> new ReferenceReceiver(config) {
                    @Override
                    public Decision accept(Delivery delivery) {
                        Decision decision = super.accept(delivery);
                        if (decision.status() / 100 == 4) {
                            record(parse(delivery.body()));
                        }
                        return decision;
                    }
                });
        for (Map.Entry<String, ReceiverFactory> receiver : broken.entrySet()) {
            for (long seed = 0; seed < 20; seed++) {
                RunResult result = LabRun.run(seed, receiver.getValue());
                for (String id : receiver.getKey().split(" ")) {
                    CheckResult check = result.invariants().get(id);
                    assertEquals(Status.FAIL, check.status(), receiver.getKey() + " " + id + ": " + check);
                    assertTrue(check.message().startsWith("seed " + seed + ": "), check.message());
                }
            }
        }
    }

    @Test
    void aReceiverOrFactoryThatThrowsGetsErrorForEveryInvariant() {
        ReceiverFactory throwsOnAccept = config -> new ReferenceReceiver(config) {
            @Override
            public Decision accept(Delivery delivery) {
                throw new IllegalStateException("broken on purpose");
            }
        };
        ReceiverFactory throwsAtOnce = config -> {
            throw new IllegalStateException("broken on purpose");
        };
        for (ReceiverFactory factory : List.of(throwsOnAccept, throwsAtOnce)) {
            for (CheckResult check : LabRun.run(9L, factory).invariants().values()) {
                assertEquals(new CheckResult(Status.ERROR,
                        "seed 9: the receiver threw IllegalStateException: broken on purpose"), check);
            }
        }
    }

    private static void addIf(boolean wrong, List<String> failures, String where, Object what) {
        if (wrong) {
            failures.add(where + ": " + what);
        }
    }
}
