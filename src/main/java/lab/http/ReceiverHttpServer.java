package lab.http;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import lab.receiver.Delivery;
import lab.receiver.Receiver;

/**
 * Serves one receiver over HTTP on the loopback address, with no logic of its own. POST /webhook hands the raw
 * body and the headers to accept, and GET /state shows the order book. The JDK server with its default executor
 * runs every exchange on its one dispatcher thread, so the receiver is called from that one thread only.
 *
 * <p>Known limits, left as they are (DECISIONS.md W10): the two contexts match any path that starts with their
 * name and any method, a body is read whole with no size limit, a receiver that throws in accept leaves the
 * client with no status, and callers write the URL with 127.0.0.1, which is the loopback address unless the JDK
 * is told to prefer IPv6.
 */
public final class ReceiverHttpServer {

    private final HttpServer server;

    private ReceiverHttpServer(HttpServer server) {
        this.server = server;
    }

    /** Binds the loopback address on a free port and starts serving. */
    public static ReceiverHttpServer start(Receiver receiver) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/webhook", exchange -> webhook(exchange, receiver));
            server.createContext("/state",
                    exchange -> reply(exchange, 200, String.join("\n", receiver.state().lines())));
            server.start();
            return new ReceiverHttpServer(server);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public void stop() {
        server.stop(0);
    }

    /** Acknowledges first and works later: the status is sent and the exchange closed before drain runs. */
    private static void webhook(HttpExchange exchange, Receiver receiver) throws IOException {
        Map<String, String> headers = new HashMap<>();
        // Plan point P3: a Delivery holds lower-case header names. A repeated header keeps its values, comma-joined.
        exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(Locale.ROOT),
                String.join(",", values)));
        Delivery delivery = new Delivery(exchange.getRequestBody().readAllBytes(), headers);
        reply(exchange, receiver.accept(delivery).status(), "");
        receiver.drain();
    }

    private static void reply(HttpExchange exchange, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
