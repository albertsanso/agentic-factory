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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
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

/** The prompt of the context pack, as the MCP endpoint serves it. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@DirtiesContext
class ContextPackPromptTest {

    private static final JsonMapper JSON = new JsonMapper();

    private static final ConcurrentLinkedQueue<String> CALLS = new ConcurrentLinkedQueue<>();

    /** What the control plane answers to a report of a pack. */
    private static final AtomicInteger PACK_STATUS = new AtomicInteger();

    /** Stands in for both the control plane and the execution process. */
    private static final HttpServer OTHERS = others();

    @TempDir
    static Path directory;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-key-file", () -> key().toString());
        registry.add("asf.control-plane-url", () -> "http://127.0.0.1:" + OTHERS.getAddress().getPort());
        registry.add("asf.execution-url", () -> "http://127.0.0.1:" + OTHERS.getAddress().getPort());
    }

    private static HttpServer others() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    var path = exchange.getRequestURI().getPath();
                    CALLS.add(path);
                    var request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    Object answer = null;
                    var status = 200;
                    if (path.equals("/run-grants")) {
                        if (request.contains("live")) {
                            answer = new RunGrant(
                                    new RunId(UUID.randomUUID()), 1, "coder", "demo", null, true,
                                    List.of("read_file"), 500, List.of(), 1_000, null);
                        } else {
                            status = 204;
                        }
                    } else if (path.endsWith("/commands")) {
                        answer = Map.of(
                                "exitCode", 0, "stdout", git(request), "stderr", "",
                                "truncated", false, "timedOut", false);
                    } else if (path.endsWith("/context-pack")) {
                        status = PACK_STATUS.get();
                    } else {
                        status = 503;
                    }
                    if (answer == null) {
                        exchange.sendResponseHeaders(status, -1);
                        return;
                    }
                    var body = JSON.writeValueAsBytes(answer);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status, body.length);
                    exchange.getResponseBody().write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A repository with one standards file. */
    private static String git(String command) {
        var object = "f".repeat(40);
        if (command.contains("rev-parse")) {
            return "abc\n";
        }
        if (command.contains("ls-tree")) {
            return "100644 blob " + object + "       6\tAGENTS.md\0";
        }
        if (command.contains("sha256sum")) {
            return "0".repeat(64) + "  -\n";
        }
        return command.contains("cat-file") ? "Rules\n" : "";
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

    @BeforeEach
    void forget() {
        CALLS.clear();
        PACK_STATUS.set(204);
    }

    private String mcp(String token, String method, String params) {
        return RestClient.create("http://localhost:" + port)
                .post()
                .uri("/mcp")
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json, text/event-stream")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"%s\", \"params\": %s}"
                        .formatted(method, params))
                .exchange((_, response) -> response.getStatusCode().value() + " "
                        + new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
    }

    private String pack(String token) {
        return mcp(token, "prompts/get", "{\"name\": \"context-pack\", \"arguments\": {\"task\": \"Do it\"}}");
    }

    @Test
    void servesThePackToTheHolderOfALiveRunToken() {
        var answer = pack("live");

        assertThat(answer).startsWith("200").contains("repository-context-", "Rules", "\"role\":\"user\"");
        assertThat(CALLS).anyMatch(path -> path.endsWith("/context-pack"));
        // It counts as no tool call: nothing is admitted or reported.
        assertThat(CALLS).noneMatch(path -> path.contains("tool-calls"));
        assertThat(pack("ended")).startsWith("401");
    }

    @Test
    void isAPromptAndNotATool() {
        assertThat(mcp("live", "tools/list", "{}")).contains("read_file").doesNotContain("context-pack");
        assertThat(mcp("live", "prompts/list", "{}")).contains("context-pack", "task");
        assertThat(mcp("live", "initialize", """
                {"protocolVersion": "2025-06-18", "capabilities": {},\
                 "clientInfo": {"name": "t", "version": "1"}}"""))
                .contains("\"prompts\"");
    }

    @Test
    void failsTheRequestWhenTheControlPlaneDoesNotRecordThePack() {
        for (var status : List.of(503, 409)) {
            PACK_STATUS.set(status);
            CALLS.clear();

            assertThat(pack("live")).contains("\"error\"").doesNotContain("\"result\"", "Rules");
            // It failed there, and not on the way.
            assertThat(CALLS).anyMatch(path -> path.endsWith("/context-pack"));
        }
    }
}
