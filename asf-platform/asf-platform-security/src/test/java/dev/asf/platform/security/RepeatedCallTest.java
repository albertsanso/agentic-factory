package dev.asf.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

class RepeatedCallTest {

    private static final int LOST = 0;
    private static final int SILENT = -1;

    private final List<HttpServer> servers = new ArrayList<>();
    private final AtomicInteger requests = new AtomicInteger();

    @AfterEach
    void stop() {
        servers.forEach(server -> server.stop(0));
    }

    /** Answers with these statuses in turn, and with the last one from then on. */
    private void serve(int port, int... statuses) throws IOException {
        var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            int status = statuses[Math.min(requests.getAndIncrement(), statuses.length - 1)];
            if (status == SILENT) {
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            } else if (status != LOST) {
                exchange.sendResponseHeaders(status, -1);
            }
            exchange.close();
        });
        server.start();
        servers.add(server);
    }

    private static int freePort() throws IOException {
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static int call(int port) {
        var requests = new JdkClientHttpRequestFactory();
        requests.setReadTimeout(Duration.ofMillis(500));
        var http = RestClient.builder()
                .baseUrl("http://127.0.0.1:" + port)
                .requestFactory(requests)
                .build();
        return RepeatedCall.of(
                () -> http.post().retrieve().toBodilessEntity().getStatusCode().value());
    }

    @Test
    void repeatsAfterARefusedConnection() throws Exception {
        int port = freePort();
        try (var later = Executors.newSingleThreadScheduledExecutor()) {
            later.schedule(
                    () -> {
                        serve(port, 200);
                        return null;
                    },
                    400,
                    TimeUnit.MILLISECONDS);

            assertThat(call(port)).isEqualTo(200);
        }
        assertThat(requests).hasValue(1);
    }

    @Test
    void repeatsAfterALostAnswerAndAfterAnswersThatNobodyWasThere() throws Exception {
        int port = freePort();
        serve(port, LOST, 503, 200);

        assertThat(call(port)).isEqualTo(200);
        assertThat(requests).hasValue(3);
    }

    @Test
    void endsWithTheLastFailureAfterThreeTries() throws Exception {
        int port = freePort();
        serve(port, 502, 504, 503);

        assertThatThrownBy(() -> call(port)).isInstanceOf(HttpServerErrorException.ServiceUnavailable.class);
        assertThat(requests).hasValue(3);
    }

    @Test
    void aRefusalAndABrokenReceiverAreFinal() throws Exception {
        int port = freePort();
        serve(port, 409, 500);

        assertThatThrownBy(() -> call(port)).isInstanceOf(HttpClientErrorException.Conflict.class);
        assertThatThrownBy(() -> call(port)).isInstanceOf(HttpServerErrorException.InternalServerError.class);
        assertThat(requests).hasValue(2);
    }

    @Test
    void doesNotWaitAgainForAProcessThatDoesNotAnswerInTime() throws Exception {
        int port = freePort();
        serve(port, SILENT);

        assertThatThrownBy(() -> call(port)).isInstanceOf(ResourceAccessException.class);
        assertThat(requests).hasValue(1);
    }
}
