package dev.asf.agentworker.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ReadinessTest {

    private static final HttpServer CONTROL_PLANE = stub();

    @TempDir
    static Path directory;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-key-file", () -> key().toString());
        registry.add("asf.worker.agents-dir", () -> "../../config/agents");
        registry.add("asf.worker.control-plane-url", () -> url(CONTROL_PLANE));
    }

    private static Path key() {
        try {
            var generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            var pem = "-----BEGIN PRIVATE KEY-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes())
                            .encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                    + "\n-----END PRIVATE KEY-----\n";
            return Files.writeString(directory.resolve("agent-worker.key"), pem);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @LocalServerPort
    int port;

    @Test
    void servesLivenessAndReadinessAndNothingElse() {
        assertThat(status(port, "/actuator/health/liveness")).isEqualTo(200);
        assertThat(status(port, "/actuator/health/readiness")).isEqualTo(200);
        for (var path : new String[] {"/", "/actuator", "/actuator/health", "/actuator/env", "/error"}) {
            assertThat(status(port, path)).as(path).isEqualTo(404);
        }

        CONTROL_PLANE.stop(0);

        assertThat(status(port, "/actuator/health/readiness")).isEqualTo(503);
        assertThat(status(port, "/actuator/health/liveness")).isEqualTo(200);
    }

    private int status(int port, String path) {
        return RestClient.create("http://127.0.0.1:" + port)
                .get()
                .uri(path)
                .exchange((_, response) -> response.getStatusCode().value());
    }

    /** Stands in for another process of the factory, which can go away. */
    private static HttpServer stub() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                exchange.getRequestBody().readAllBytes();
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String url(HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
