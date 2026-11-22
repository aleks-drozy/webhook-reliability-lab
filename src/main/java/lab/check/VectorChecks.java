package lab.check;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lab.receiver.Receiver;
import lab.receiver.ReceiverConfig;
import lab.sig.Schemes;
import lab.sig.SignatureScheme;
import lab.sig.VectorFile;
import lab.sig.VectorFile.Vector;
import lab.sig.Verdict;

/**
 * The vector checks VEC-HEX and VEC-B64, and the work behind the vectors command. Every row of
 * vectors/vectors.tsv goes to a new receiver set up with the row's accepted secrets, tolerance and clock. A row
 * whose expected verdict is VALID must get a 2xx and leave one order after the drain. Any other row must get a
 * 4xx and leave none. The duplicate row is sent twice to its receiver: both answers must be 2xx and the order
 * must be there once. The rule field is R1, because every row is a signature check on the raw bytes.
 */
public final class VectorChecks {

    private VectorChecks() {
    }

    static List<Check> all() {
        return List.of(new Check("VEC-HEX", "R1", factory -> check(factory, "timestamped-hex")),
                new Check("VEC-B64", "R1", factory -> check(factory, "timestamped-base64")));
    }

    /**
     * The vectors command: one line per row with the verdict the scheme gives and the class each receiver
     * answers, then a total. Returns 1 if any row is not as expected, and 0 otherwise.
     */
    public static int print(PrintStream out, List<ReceiverFactory> receivers) {
        List<Vector> rows = VectorFile.read(Path.of(VectorFile.PATH));
        int mismatches = 0;
        for (Vector v : rows) {
            Verdict actual = scheme(v).verify(v.deliveredBody(), v.header(), v.acceptSecrets(), v.now(), v.tolerance());
            boolean ok = actual == v.expect();
            StringBuilder classes = new StringBuilder();
            for (ReceiverFactory factory : receivers) {
                Receiver receiver = newReceiver(v, factory);
                String got = answer(receiver, v);
                ok = ok && got.equals(expectedClass(v));
                classes.append("  ").append(receiver.name()).append(' ').append(got);
            }
            mismatches += ok ? 0 : 1;
            out.println(String.format(Locale.ROOT, "%-9s %-18s %-16s expect %-21s got %-21s%s%s", v.id(), v.scheme(),
                    v.caseName(), v.expect(), actual, classes, ok ? "" : "  MISMATCH"));
        }
        int asExpected = rows.size() - mismatches;
        out.println("total " + rows.size() + " vectors, " + asExpected + " as expected, " + mismatches + " mismatches");
        return mismatches == 0 ? 0 : 1;
    }

    private static CheckResult check(ReceiverFactory factory, String schemeName) {
        List<Vector> rows = VectorFile.read(Path.of(VectorFile.PATH)).stream()
                .filter(v -> v.scheme().equals(schemeName)).toList();
        if (rows.isEmpty()) {
            return new CheckResult(Status.ERROR, "no vector rows for " + schemeName);
        }
        List<String> problems = new ArrayList<>();
        for (Vector v : rows) {
            int times = v.caseName().equals("duplicate") ? 2 : 1;
            String want = (expectedClass(v) + " ").repeat(times) + "then " + (v.expect() == Verdict.VALID ? 1 : 0);
            String got = sendAndDrain(v, factory, times);
            if (!got.equals(want)) {
                problems.add(v.id() + " " + v.caseName() + " got " + got + " order(s), want " + want);
            }
        }
        return Checks.verdict(problems, rows.size(), "vector rows got the wrong class or left the wrong state");
    }

    /** Sends the row's delivery a number of times to one new receiver: each answer's class, then the orders left. */
    private static String sendAndDrain(Vector v, ReceiverFactory factory, int times) {
        Receiver receiver = newReceiver(v, factory);
        StringBuilder classes = new StringBuilder();
        for (int i = 0; i < times; i++) {
            classes.append(answer(receiver, v)).append(' ');
        }
        receiver.drain();
        return classes + "then " + receiver.state().lines().size();
    }

    private static SignatureScheme scheme(Vector v) {
        return Schemes.byName(v.scheme());
    }

    private static Receiver newReceiver(Vector v, ReceiverFactory factory) {
        return factory.create(new ReceiverConfig(scheme(v), v.acceptSecrets(), v.tolerance(), v::now));
    }

    /** Sends the row's delivery and gives the class of the answer, such as 2xx. */
    private static String answer(Receiver receiver, Vector v) {
        int status = receiver.accept(Checks.delivery(scheme(v), v.deliveredBody(), v.header())).status();
        return status / 100 + "xx";
    }

    /** 2xx for a row that is VALID and 4xx for any other. */
    private static String expectedClass(Vector v) {
        return v.expect() == Verdict.VALID ? "2xx" : "4xx";
    }
}
