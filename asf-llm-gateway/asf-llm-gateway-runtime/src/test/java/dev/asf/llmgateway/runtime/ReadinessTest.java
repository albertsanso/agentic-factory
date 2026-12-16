package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@DirtiesContext
class ReadinessTest {

    private static final HttpServer CONTROL_PLANE = stub();

    @TempDir
    static Path directory;

    private static Path identities;

    private static synchronized Path identities() {
        if (identities == null) {
            identities = Identities.in(directory);
        }
        return identities;
    }

    @BeforeAll
    static void credentials() {
        // As good as ANTHROPIC_API_KEY, which a test cannot set.
        System.setProperty("anthropic.apiKey", "test-key");
    }

    @AfterAll
    static void cleanUp() {
        System.clearProperty("anthropic.apiKey");
        CONTROL_PLANE.stop(0);
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-public-keys-dir", () -> identities().resolve("public-keys").toString());
        registry.add("asf.service-key-file", () -> identities().resolve("keys/llm-gateway.key").toString());
        registry.add("asf.llm.prices-file", () -> "../../config/model-prices.yaml");
        registry.add("asf.control-plane-url", () -> url(CONTROL_PLANE));
    }

    @LocalManagementPort
    int management;

    @Test
    void isReadyWhileTheControlPlaneAnswers() {
        assertThat(status(management, "/actuator/health/readiness")).isEqualTo(200);

        CONTROL_PLANE.stop(0);

        assertThat(status(management, "/actuator/health/readiness")).isEqualTo(503);
        assertThat(status(management, "/actuator/health/liveness")).isEqualTo(200);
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
