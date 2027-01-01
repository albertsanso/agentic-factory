package dev.asf.operations.prometheus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import dev.asf.operations.core.TelemetryRefused;
import dev.asf.operations.core.TelemetryUnavailable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PrometheusTelemetryTest {

    private static final Instant FROM = Instant.ofEpochSecond(1_000);
    private static final Instant TO = Instant.ofEpochSecond(1_600);

    private HttpServer server;
    private int status = 200;
    private String answer = "";
    private final List<String> requests = new ArrayList<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/query_range", exchange -> {
            requests.add(exchange.getRequestHeaders().getFirst("Authorization") + " " + URLDecoder.decode(
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
                    StandardCharsets.UTF_8));
            var body = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private List<Double> samples() {
        return new PrometheusTelemetry("http://127.0.0.1:" + server.getAddress().getPort(), "secret")
                .samples("rate(x{a=\"b\"}[5m])", FROM, TO);
    }

    private static String series(String... values) {
        var pairs = new ArrayList<String>();
        for (var value : values) {
            pairs.add("[1000,\"" + value + "\"]");
        }
        return "{\"metric\":{},\"values\":[" + String.join(",", pairs) + "]}";
    }

    private static String matrix(String... series) {
        return "{\"status\":\"success\",\"data\":{\"resultType\":\"matrix\",\"result\":["
                + String.join(",", series) + "]}}";
    }

    @Test
    void readsTheValuesOfTheOneSeriesWithoutWhatIsNoNumber() {
        answer = matrix(series("1.5", "NaN", "+Inf", "2"));

        assertEquals(List.of(1.5, 2.0), samples());
        assertEquals("Bearer secret query=rate(x{a=\"b\"}[5m])&start=1000&end=1600&step=60", requests.getFirst());
    }

    @Test
    void noSeriesGivesNoSamples() {
        answer = matrix();

        assertEquals(List.of(), samples());
    }

    @Test
    void severalSeriesAndAWrongQueryAreRefused() {
        answer = matrix(series("1"), series("2"));
        assertThrows(TelemetryRefused.class, this::samples);

        status = 400;
        assertThrows(TelemetryRefused.class, this::samples);
    }

    @Test
    void aServerThatFailsCanBeAskedAgain() {
        status = 503;

        assertThrows(TelemetryUnavailable.class, this::samples);
    }
}
