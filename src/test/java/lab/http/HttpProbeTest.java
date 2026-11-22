package lab.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import lab.planted.Planted;
import lab.planted.PlantedCatalogue;
import lab.receiver.Decision;
import lab.receiver.Delivery;
import lab.receiver.Outcome;
import lab.receiver.Receiver;
import lab.receiver.ReceiverConfig;
import lab.receiver.ReferenceReceiver;
import lab.sig.Schemes;
import lab.sig.SignatureScheme;

/** The probe and the server over real loopback sockets, on a port the system picks. */
class HttpProbeTest {

    private static final long NOW = 1_800_000_000L;
    private static final String SECRET = "demo-secret-not-real-0001";
    private static final SignatureScheme SCHEME = Schemes.byName("timestamped-hex");
    private static final ReceiverConfig CONFIG = new ReceiverConfig(SCHEME, List.of(SECRET), 300, () -> NOW);

    private static URI url(ReceiverHttpServer server, String path) {
        return URI.create("http://127.0.0.1:" + server.port() + path);
    }

    /** Probes the server and returns the names of the cases that failed. */
    private static List<String> failingCases(ReceiverHttpServer server) {
        List<ProbeRow> rows = Probe.run(url(server, "/webhook"), SCHEME, SECRET, () -> NOW);
        assertEquals(7, rows.size());
        return rows.stream().filter(row -> !row.pass()).map(ProbeRow::caseName).toList();
    }

    /** Puts the receiver behind its own server, probes it and stops the server. */
    private static List<String> failingCases(Receiver receiver) {
        ReceiverHttpServer server = ReceiverHttpServer.start(receiver);
        try {
            return failingCases(server);
        } finally {
            server.stop();
        }
    }

    @Test
    void theReferenceReceiverPassesAndItsStateOverHttpEqualsTheStateInProcess() throws Exception {
        Receiver reference = new ReferenceReceiver(CONFIG);
        ReceiverHttpServer server = ReceiverHttpServer.start(reference);
        try (HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build()) {
            assertEquals(List.of(), failingCases(server));
            HttpRequest get = HttpRequest.newBuilder(url(server, "/state")).build();
            String state = client.send(get, HttpResponse.BodyHandlers.ofString()).body();
            assertEquals(List.of("ord_probe facts=[CREATED] notes=[note_ord_probe_a] fulfilments=0"),
                    reference.state().lines());
            assertEquals(String.join("\n", reference.state().lines()), state);
        } finally {
            server.stop();
        }
    }

    @Test
    void aStubThatAnswers2xxToEverythingFailsAndTheFailingCasesAreNamed() {
        Receiver always2xx = new ReferenceReceiver(CONFIG) {
            @Override
            public Decision accept(Delivery delivery) {
                return new Decision(200, Outcome.ACCEPTED, "stub");
            }
        };
        assertEquals(List.of("tampered body", "wrong secret", "stale timestamp", "missing header"),
                failingCases(always2xx));
    }

    /** Two planted receivers over real sockets, each failing the cases its one fault breaks (criterion 11). */
    @Test
    void twoPlantedReceiversFailTheProbeAndTheFailingCasesAreNamed() {
        List<Planted> two = PlantedCatalogue.receivers().subList(0, 2);
        assertEquals("P01-no-signature-check P02-reserialised-body", two.get(0).id() + " " + two.get(1).id());
        assertEquals(List.of("tampered body", "wrong secret", "stale timestamp", "missing header"),
                failingCases(two.get(0).factory().create(CONFIG)));
        assertEquals(List.of("re-spaced body"), failingCases(two.get(1).factory().create(CONFIG)));
    }

    /** A loopback address before an @ is user info, not the host (review of 2026-11-22). */
    @Test
    void aHostThatIsNotLoopbackIsRefusedWithTheExactMessage() {
        for (String url : List.of("http://example.org/hook", "http://127.0.0.1.example.org/", "http://LOCALHOST/",
                "http://127.0.0.1@example.org/", "http://127.0.0.1:80@example.org/")) {
            URI remote = URI.create(url);
            IllegalArgumentException refused =
                    assertThrows(IllegalArgumentException.class, () -> Probe.run(remote, SCHEME, SECRET, () -> NOW));
            assertEquals("refused: host is not loopback", refused.getMessage(), url);
        }
    }
}
