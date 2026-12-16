package dev.asf.toolgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.platform.kernel.RunId;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** A control plane that knows the token but cannot admit a call. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@DirtiesContext
class UnadmittedCallTest {

    private static final JsonMapper JSON = new JsonMapper();

    private static final ConcurrentLinkedQueue<String> CALLS = new ConcurrentLinkedQueue<>();

    /** Stands in for both the control plane and the execution process. */
    private static final HttpServer OTHERS = others();

    @TempDir
    static Path directory;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-key-file", () -> key().toString());
        registry.add("asf.agents-dir", () -> Path.of("../../config/agents").toAbsolutePath().normalize().toString());
        registry.add("asf.control-plane-url", () -> "http://127.0.0.1:" + OTHERS.getAddress().getPort());
        registry.add("asf.execution-url", () -> "http://127.0.0.1:" + OTHERS.getAddress().getPort());
    }

    private static HttpServer others() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                var path = exchange.getRequestURI().getPath();
                CALLS.add(path);
                if (path.equals("/run-grants")) {
                    var body = JSON.writeValueAsBytes(
                            new RunGrant(new RunId(UUID.randomUUID()), 1, "coder", "demo", null, true));
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                } else {
                    exchange.sendResponseHeaders(503, -1);
                }
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @AfterAll
    static void stopOthers() {
        OTHERS.stop(0);
    }

    private static Path key() {
        try {
            var generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            var pem = "-----BEGIN PRIVATE KEY-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes())
                            .encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                    + "\n-----END PRIVATE KEY-----\n";
            return Files.writeString(directory.resolve("tool-gateway.key"), pem);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @LocalServerPort
    int port;

    @Test
    void failsTheRequestAndRunsNothing() {
        var answer = RestClient.create("http://localhost:" + port)
                .post()
                .uri("/mcp")
                .header("Authorization", "Bearer token")
                .header("Accept", "application/json, text/event-stream")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"jsonrpc": "2.0", "id": 1, "method": "tools/call",\
                         "params": {"name": "read_file", "arguments": {"path": "README.md"}}}""")
                .exchange((_, response) -> response.getStatusCode().value() + " "
                        + new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));

        // A JSON-RPC error, which an MCP client raises, and not a result that is marked as an error.
        assertThat(answer).contains("\"error\"").doesNotContain("isError").doesNotContain("\"result\"");
        assertThat(CALLS).anyMatch(path -> path.endsWith("/tool-calls")).noneMatch(path -> path.startsWith("/sandboxes"));
    }
}
