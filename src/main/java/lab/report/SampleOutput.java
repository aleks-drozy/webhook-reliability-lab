package lab.report;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.LongStream;
import lab.check.LabRun;
import lab.check.ReceiverFactory;
import lab.check.RunResult;
import lab.planted.Planted;
import lab.planted.PlantedCatalogue;
import lab.receiver.ReferenceReceiver;
import lab.sender.FaultKind;
import lab.sig.SignatureScheme;

/**
 * The fault matrix: one row per fault kind, with the deliveries sent over all the seeded runs, the class a correct
 * receiver answers, and how many got that class from the reference receiver and from the careless receiver. It is
 * part 2 of the demo and the sample block of the README.
 */
public final class SampleOutput {

    private static final String ROW = "%-56s %6s  %-6s  %-18s  %s\n";

    private SampleOutput() {
    }

    /** The README's sample block: the matrix for the demo's default seeds and the config's scheme. */
    public static String block() {
        List<Long> seeds = LongStream.range(0, ConsoleReport.DEFAULT_SEED_COUNT).boxed().toList();
        SignatureScheme scheme = ConsoleReport.config().scheme();
        return matrix(runs(seeds, scheme, ReferenceReceiver::new), seeds, scheme, PlantedCatalogue.careless());
    }

    /** The matrix for these runs of the reference receiver, and the careless receiver run over the same seeds. */
    static String matrix(List<RunResult> reference, List<Long> seeds, SignatureScheme scheme,
            Optional<Planted> careless) {
        Optional<List<RunResult>> other = careless.map(item -> runs(seeds, scheme, item.factory()));
        StringBuilder text = new StringBuilder("Fault matrix: deliveries that got the expected class, of those sent\n");
        text.append(String.format(Locale.ROOT, ROW, "fault kind", "sent", "expect", "reference receiver",
                "careless receiver (broken on purpose)"));
        for (FaultKind kind : FaultKind.values()) {
            String plantedResult = other.map(runs -> result(runs, kind)).orElse(ConsoleReport.NOT_REGISTERED);
            text.append(String.format(Locale.ROOT, ROW, kind.label(), total(reference, kind, false),
                    kind.expectedClass(), result(reference, kind), plantedResult));
        }
        return text.toString();
    }

    static List<RunResult> runs(List<Long> seeds, SignatureScheme scheme, ReceiverFactory factory) {
        return seeds.stream().map(seed -> LabRun.run(seed, scheme, factory)).toList();
    }

    private static int total(List<RunResult> runs, FaultKind kind, boolean asExpected) {
        return runs.stream().mapToInt(run -> (asExpected ? run.asExpected() : run.sent()).get(kind)).sum();
    }

    private static String result(List<RunResult> runs, FaultKind kind) {
        return total(runs, kind, true) + " of " + total(runs, kind, false);
    }
}
