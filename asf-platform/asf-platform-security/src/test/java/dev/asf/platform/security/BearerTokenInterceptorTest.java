package dev.asf.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class BearerTokenInterceptorTest {

    /** A clock that moves only when the test says so. */
    private static final class TestClock extends Clock {

        private volatile Instant now = Instant.parse("2026-12-14T10:00:00Z");

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private final List<String> received = new CopyOnWriteArrayList<>();
    private final TestClock clock = new TestClock();
    private final Keys worker = Keys.generate();
    private HttpServer server;
    private RestClient http;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                received.add(exchange.getRequestHeaders().getFirst("Authorization"));
                exchange.sendResponseHeaders(204, -1);
            }
        });
        server.start();
        var issuer = new TokenIssuer(ServiceName.AGENT_WORKER, worker.privateKey(), clock);
        http = RestClient.builder()
                .baseUrl("http://localhost:" + server.getAddress().getPort())
                .requestInterceptor(new BearerTokenInterceptor(issuer, ServiceName.CONTROL_PLANE, clock))
                .build();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void call() {
        http.get().uri("/").retrieve().toBodilessEntity();
    }

    @Test
    void sendsATokenAndReplacesItOneMinuteBeforeItExpires() {
        var verifier = new TokenVerifier(
                Map.of(ServiceName.AGENT_WORKER, List.of(worker.publicKey())), ServiceName.CONTROL_PLANE, clock);
        var start = clock.now;
        call();
        clock.now = start.plus(Duration.ofSeconds(239));
        call();
        clock.now = start.plus(Duration.ofSeconds(240));
        call();

        assertThat(received).allSatisfy(header -> assertThat(header).startsWith("Bearer "));
        assertThat(received.get(1)).isEqualTo(received.get(0));
        assertThat(received.get(2)).isNotEqualTo(received.get(1));
        assertThat(verifier.verify(received.get(2).substring("Bearer ".length()))).isEqualTo(ServiceName.AGENT_WORKER);
    }

    @Test
    void parallelCallsShareOneToken() {
        parallelCalls();
        // An ES256 signature differs every time, so one value means that one token was signed.
        assertThat(new HashSet<>(received)).hasSize(1);
        var first = received.getFirst();
        received.clear();

        clock.now = clock.now.plus(Duration.ofSeconds(240));
        parallelCalls();

        assertThat(new HashSet<>(received)).hasSize(1).doesNotContain(first);
    }

    private void parallelCalls() {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 50; i++) {
                executor.submit(this::call);
            }
        }
        assertThat(received).hasSize(50);
    }
}
