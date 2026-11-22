package lab.http;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongSupplier;
import lab.event.Event;
import lab.event.EventCodec;
import lab.event.Timeline;
import lab.sig.Schemes;
import lab.sig.SignatureScheme;

/**
 * Sends a short fixed list of signed deliveries to a receiver over HTTP and compares each status class with the
 * one a correct receiver answers. It talks to loopback only: the host is read from the text of the URL, so no
 * name is looked up before the refusal, and there is no switch that allows another host.
 */
public final class Probe {

    public static final String REFUSED = "refused: host is not loopback";

    private static final List<String> LOOPBACK_HOSTS = List.of("127.0.0.1", "localhost", "[::1]");

    /** One day, far outside the 300 second tolerance of the example config. */
    private static final long STALE_SECONDS = 86_400;

    private record Case(String name, int expectedClass, byte[] body, String header) {
    }

    private Probe() {
    }

    /** Throws IllegalArgumentException with {@link #REFUSED}, before anything is sent, for a host not on the list. */
    public static List<ProbeRow> run(URI url, SignatureScheme scheme, String secret, LongSupplier now) {
        if (url.getHost() == null || !LOOPBACK_HOSTS.contains(url.getHost())) {
            throw new IllegalArgumentException(REFUSED);
        }
        List<ProbeRow> rows = new ArrayList<>();
        HttpClient.Builder client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY);
        try (HttpClient http = client.version(HttpClient.Version.HTTP_1_1).build()) {
            for (Case c : cases(scheme, secret, now.getAsLong())) {
                HttpRequest.Builder request = HttpRequest.newBuilder(url).POST(BodyPublishers.ofByteArray(c.body()));
                if (c.header() != null) {
                    request.header(scheme.headerName(), c.header());
                }
                int status = http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
                rows.add(new ProbeRow(c.name(), c.expectedClass() + "xx", status, status / 100 == c.expectedClass()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        return rows;
    }

    /** In the order they are sent. Each delivery a correct receiver rejects would mark the order paid. */
    private static List<Case> cases(SignatureScheme scheme, String secret, long now) {
        List<Event> timeline = Timeline.forOrder("ord_probe", true);
        byte[] created = EventCodec.encode(timeline.get(0));
        byte[] paid = EventCodec.encode(timeline.get(1));
        // Plan point P8: re-spaced first and then signed, so it is a valid delivery of the exact bytes.
        String note = new String(EventCodec.encode(timeline.get(2)), StandardCharsets.UTF_8);
        byte[] respaced = note.replace(",", ", ").getBytes(StandardCharsets.UTF_8);
        List<String> secrets = List.of(secret);
        return List.of(new Case("valid", 2, created, scheme.sign(created, secrets, now)),
                new Case("duplicate", 2, created, scheme.sign(created, secrets, now)),
                new Case("re-spaced body", 2, respaced, scheme.sign(respaced, secrets, now)),
                new Case("tampered body", 4, paid, scheme.sign(created, secrets, now)),
                new Case("wrong secret", 4, paid, scheme.sign(paid, List.of(secret + "-wrong"), now)),
                new Case("stale timestamp", 4, paid, scheme.sign(paid, secrets, now - STALE_SECONDS)),
                new Case("missing header", 4, paid, null));
    }

    /**
     * The probe command. Every option is required. A missing option, an unset variable and a host that is not
     * loopback are IllegalArgumentExceptions, checked in that order (plan point P18), and Main turns them into
     * exit code 2. The secret is read from the variable and never printed. Exit 1 when a case fails.
     */
    public static int command(Map<String, String> options, PrintStream out, Function<String, String> env) {
        if (options.size() != 3) {
            throw new IllegalArgumentException("usage: probe --url <u> --scheme <name> --secret-env <VAR>");
        }
        String variable = options.get("--secret-env");
        String secret = env.apply(variable);
        if (secret == null || secret.isEmpty()) {
            throw new IllegalArgumentException("the environment variable " + variable + " is not set");
        }
        URI url = URI.create(options.get("--url"));
        LongSupplier clock = () -> System.currentTimeMillis() / 1000;
        List<ProbeRow> rows = run(url, Schemes.byName(options.get("--scheme")), secret, clock);
        for (ProbeRow row : rows) {
            out.println(String.format(Locale.ROOT, "%-16s expect %s got %d %s", row.caseName(), row.expectedClass(),
                    row.actualStatus(), row.pass() ? "PASS" : "FAIL"));
        }
        long passed = rows.stream().filter(ProbeRow::pass).count();
        out.println("probe: " + passed + " of " + rows.size() + " cases as expected");
        return passed == rows.size() ? 0 : 1;
    }
}
