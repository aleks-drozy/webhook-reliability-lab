package lab.report;

import java.awt.Desktop;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import lab.check.Check;
import lab.check.CheckCatalogue;
import lab.check.Checks;
import lab.check.IdemChecks;
import lab.check.RunResult;
import lab.check.Status;
import lab.http.Probe;
import lab.http.ProbeRow;
import lab.http.ReceiverHttpServer;
import lab.planted.Planted;
import lab.planted.PlantedCatalogue;
import lab.planted.Register;
import lab.planted.ScoreRow;
import lab.planted.Scoreboard;
import lab.receiver.ReceiverConfig;
import lab.sender.Secrets;
import lab.sig.Schemes;
import lab.sig.SignatureScheme;

/**
 * The demo's console report, in the order of spec section 10: header, fault matrix, invariants, receivers broken
 * on purpose, idempotency rules and the loopback HTTP run. Every figure comes from a run made while it is built.
 * The report is clean when every correct receiver passes everything, and the demo exits 1 when it is not.
 */
public final class ConsoleReport {

    /** The demo's default number of seeds, picked from a timed run (DECISIONS.md, module 8). */
    public static final int DEFAULT_SEED_COUNT = 1000;
    public static final String NOT_REGISTERED = "not registered yet";

    private final StringBuilder text = new StringBuilder();
    private boolean clean = true;

    private ConsoleReport() {
    }

    public String text() {
        return text.toString();
    }

    public boolean clean() {
        return clean;
    }

    /** The demo command: --seeds N and --scheme name, both optional. Bad values are IllegalArgumentExceptions. */
    public static int command(Map<String, String> options, boolean open, PrintStream out) {
        int count = Integer.parseInt(options.getOrDefault("--seeds", String.valueOf(DEFAULT_SEED_COUNT)));
        if (count < 1) {
            throw new IllegalArgumentException("--seeds must be at least 1");
        }
        String scheme = options.getOrDefault("--scheme", config().scheme().name());
        List<Long> seeds = LongStream.range(0, count).boxed().toList();
        ConsoleReport report = run(seeds, Schemes.byName(scheme), PlantedCatalogue.correctReceivers(),
                PlantedCatalogue.receivers(), PlantedCatalogue.careless());
        return print(report, Path.of(HtmlReport.PATH), open, out);
    }

    /** Prints the report, writes it as a page, opens the page only when asked, and ends with the page's path. */
    public static int print(ConsoleReport report, Path page, boolean open, PrintStream out) {
        out.print(report.text());
        HtmlReport.write(page, report.text());
        if (open) {
            try {
                Desktop.getDesktop().browse(page.toAbsolutePath().toUri());
            } catch (IOException | UnsupportedOperationException e) {
                out.println("could not open a browser: " + e.getMessage());
            }
        }
        out.println(page.toString().replace('\\', '/'));
        return report.clean() ? 0 : 1;
    }

    /** Builds parts 1 to 6. Part 7, the path of the page, is printed by {@link #print}. */
    public static ConsoleReport run(List<Long> seeds, SignatureScheme scheme, List<Planted> correct,
            List<Planted> planted, Optional<Planted> careless) {
        ConsoleReport report = new ConsoleReport();
        report.text.append("Webhook Reliability Lab\n");
        report.text.append("built against public API docs, synthetic events, made-up secrets,"
                + " nothing leaves this machine\n");
        report.text.append("seeds " + seeds.get(0) + " to " + seeds.get(seeds.size() - 1) + " (" + seeds.size()
                + " seeded runs per receiver), scheme " + scheme.name() + "\n\n");
        // The first correct receiver's runs feed both the matrix and part 3, so they are made once.
        List<RunResult> first = SampleOutput.runs(seeds, scheme, correct.get(0).factory());
        report.text.append(SampleOutput.matrix(first, seeds, scheme, careless));
        report.invariants(seeds, scheme, correct, first);
        report.planted(planted);
        report.idempotency();
        report.loopback(scheme, correct.get(0), planted);
        return report;
    }

    /** Part 3: the seeded runs judged on I1 to I6, and the false alarms from the catalogue checks. */
    private void invariants(List<Long> seeds, SignatureScheme scheme, List<Planted> correct, List<RunResult> first) {
        List<Check> checks = CheckCatalogue.receiverChecks();
        List<ScoreRow> scores = Scoreboard.run(checks, correct, Register.load());
        text.append("\nInvariants I1 to I6 in the seeded runs, and false alarms in the " + checks.size() + " checks\n");
        for (int i = 0; i < correct.size(); i++) {
            List<RunResult> runs = i == 0 ? first : SampleOutput.runs(seeds, scheme, correct.get(i).factory());
            long broken = runs.stream().filter(run -> !run.allPass()).count();
            String found = broken == 0 ? "no violation found in " + seeds.size() + " seeded runs"
                    : "violations found in " + broken + " of " + seeds.size() + " seeded runs";
            ScoreRow score = scores.get(i);
            String notRun = score.status().equals("DID_NOT_RUN") ? ", some checks did not run" : "";
            text.append(correct.get(i).id() + " receiver: " + found + ", " + score.killingChecks().size()
                    + " false alarms" + notRun + "\n");
            clean = clean && broken == 0 && score.status().equals("SURVIVED");
        }
    }

    /**
     * Part 4: the planted receivers scored now, with the current checks, and labelled so. The figures are not
     * typed in: before 2026-11-22 a fixed line said that round 2 was not run (DECISIONS.md W8). The rounds
     * recorded so far are named, and ScoreboardTest holds the scoreboard to the latest one. Survivors come first.
     */
    private void planted(List<Planted> planted) {
        List<Check> checks = CheckCatalogue.receiverChecks();
        List<ScoreRow> scores = Scoreboard.run(checks, planted, Register.load());
        long caught = scores.stream().filter(row -> row.status().equals("CAUGHT")).count();
        text.append("\nReceivers broken on purpose\ncurrent checks: " + (planted.isEmpty() ? NOT_REGISTERED
                : planted.size() + " planted, " + caught + " caught, " + (planted.size() - caught) + " not caught"));
        text.append(" (rounds recorded: " + String.join(", ", Scoreboard.ROUNDS) + ")\n");
        List<Integer> survivorsFirst = IntStream.range(0, scores.size()).boxed()
                .sorted(Comparator.comparing(i -> scores.get(i).status().equals("CAUGHT"))).toList();
        for (int i : survivorsFirst) {
            List<String> killers = scores.get(i).killingChecks();
            // The same check objects as the scores, so a seeded check reads the runs it made for them. Its message
            // starts with the seed that caught the receiver.
            List<Check> first = checks.stream().filter(check -> killers.contains(check.id())).limit(1).toList();
            String how = first.isEmpty() ? "not caught" : "caught by " + first.get(0).id() + ": "
                    + Checks.run(first.get(0), planted.get(i).factory()).message();
            text.append(scores.get(i).id() + " " + scores.get(i).status() + ", " + planted.get(i).description() + ", "
                    + how + "\n");
        }
    }

    /** Part 5: ID1 to ID7 against the lab's store. */
    private void idempotency() {
        long hold = IdemChecks.all().stream()
                .filter(check -> IdemChecks.run(check, IdemChecks.referenceStore()).status() == Status.PASS).count();
        text.append("\nIdempotency rules: " + hold + " of " + IdemChecks.all().size() + " hold (ID1 to ID7)\n");
        clean = clean && hold == IdemChecks.all().size();
    }

    /** Part 6: the probe over real loopback sockets, against the reference receiver and two planted ones. */
    private void loopback(SignatureScheme scheme, Planted reference, List<Planted> planted) {
        Secrets.Config config = config();
        String secret = config.secrets().current();
        LongSupplier clock = () -> System.currentTimeMillis() / 1000;
        ReceiverConfig receiverConfig = new ReceiverConfig(scheme, List.of(secret), config.toleranceSec(), clock);
        List<Planted> probed = new ArrayList<>(List.of(reference));
        probed.addAll(planted.stream().limit(2).toList());
        text.append("\nLoopback HTTP run, real sockets on 127.0.0.1\n");
        for (Planted item : probed) {
            ReceiverHttpServer server = ReceiverHttpServer.start(item.factory().create(receiverConfig));
            try {
                URI url = URI.create("http://127.0.0.1:" + server.port() + "/webhook");
                List<ProbeRow> rows = Probe.run(url, scheme, secret, clock);
                List<String> failed = rows.stream().filter(row -> !row.pass()).map(ProbeRow::caseName).toList();
                text.append(item.id() + " receiver on port " + server.port() + ": " + (rows.size() - failed.size())
                        + " of " + rows.size() + " probe cases as expected"
                        + (failed.isEmpty() ? "" : ", failed: " + String.join(", ", failed)) + "\n");
                clean = clean && (item != reference || failed.isEmpty());
            } finally {
                server.stop();
            }
        }
        if (planted.isEmpty()) {
            text.append("planted receivers: " + NOT_REGISTERED + "\n");
        }
        text.append("\n");
    }

    /** The example config: the secrets, the tolerance and the default scheme. */
    static Secrets.Config config() {
        return Secrets.load(Path.of(Secrets.EXAMPLE_FILE));
    }
}
