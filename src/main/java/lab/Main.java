package lab;

import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lab.check.IdemChecks;
import lab.check.VectorChecks;
import lab.http.Probe;
import lab.planted.Scoreboard;
import lab.receiver.AlternateReceiver;
import lab.receiver.ReferenceReceiver;
import lab.report.ConsoleReport;
import lab.report.Counts;
import lab.report.HtmlReport;
import lab.report.SampleOutput;
import lab.report.Traceability;

/** Command line entry point. The demo scripts start this file with the JDK source launcher. */
public final class Main {

    static final String USAGE = "usage: demo [--seeds N] [--scheme name] [--open] | sample | counts | trace | report"
            + " | idempotency | vectors | scoreboard | probe";

    private Main() {
    }

    public static void main(String[] args) {
        int code = run(args, System.out);
        System.out.flush();
        if (code != 0) {
            System.exit(code);
        }
    }

    static int run(String[] args, PrintStream out) {
        return run(args, out, System::getenv);
    }

    /**
     * Runs one command and returns the exit code: 0 success, 1 failed check, 2 bad usage. Environment variables
     * are read through env, so a test can pass its own lookup instead of setting a real variable.
     */
    static int run(String[] args, PrintStream out, Function<String, String> env) {
        if (args.length == 0) {
            out.println(USAGE);
            return 2;
        }
        if (args[0].equals("counts")) {
            return counts(out);
        }
        if (args[0].equals("sample")) {
            out.print(SampleOutput.block());
            return 0;
        }
        if (args[0].equals("trace")) {
            Traceability.write(Path.of(Traceability.PATH));
            out.println(Traceability.PATH);
            return 0;
        }
        if (args[0].equals("report")) {
            HtmlReport.write(Path.of(HtmlReport.PATH));
            out.println(HtmlReport.PATH);
            return 0;
        }
        if (args[0].equals("idempotency")) {
            return IdemChecks.print(out);
        }
        if (args[0].equals("vectors")) {
            return VectorChecks.print(out, List.of(ReferenceReceiver::new, AlternateReceiver::new));
        }
        if (List.of("demo", "scoreboard", "probe").contains(args[0])) {
            return withOptions(args, out, env);
        }
        out.println(USAGE);
        return 2;
    }

    /** The commands that take options. They throw IllegalArgumentException for bad usage, which is exit 2. */
    private static int withOptions(String[] args, PrintStream out, Function<String, String> env) {
        try {
            if (args[0].equals("demo")) {
                // --open is the one option with no value, so it is taken out before the pairs are read.
                String[] rest = Arrays.stream(args).filter(arg -> !arg.equals("--open")).toArray(String[]::new);
                return ConsoleReport.command(options(rest, "--seeds", "--scheme"), rest.length < args.length, out);
            }
            if (args[0].equals("probe")) {
                return Probe.command(options(args, "--url", "--scheme", "--secret-env"), out, env);
            }
            return Scoreboard.command(options(args, "--round", "--frozen-at", "--write"), out);
        } catch (IllegalArgumentException e) {
            out.println(e.getMessage());
            return 2;
        }
    }

    /** Reads the "--name value" pairs after the command word. Only the names given are allowed. */
    static Map<String, String> options(String[] args, String... known) {
        Map<String, String> options = new HashMap<>();
        for (int i = 1; i < args.length; i += 2) {
            if (!List.of(known).contains(args[i])) {
                throw new IllegalArgumentException("unknown option: " + args[i]);
            }
            if (i + 1 == args.length) {
                throw new IllegalArgumentException("no value after " + args[i]);
            }
            options.put(args[i], args[i + 1]);
        }
        return options;
    }

    private static int counts(PrintStream out) {
        try {
            out.print(Counts.block());
            return 0;
        } catch (UncheckedIOException e) {
            out.println("counts: " + e.getMessage().replace('\\', '/') + " (run it from the repo root)");
            return 1;
        }
    }
}
