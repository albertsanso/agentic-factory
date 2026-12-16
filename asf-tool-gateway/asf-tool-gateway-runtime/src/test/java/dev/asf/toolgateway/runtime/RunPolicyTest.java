package dev.asf.toolgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.api.ToolCallAnswer;
import dev.asf.agentexecution.api.ToolRule;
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
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Two runs of one role with different agent versions, over MCP. The control plane is a stand-in. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@DirtiesContext
class RunPolicyTest {

    private static final JsonMapper JSON = new JsonMapper();

    /** What the gateway asked the control plane to admit. */
    private static final List<JsonNode> ADMISSIONS = new CopyOnWriteArrayList<>();

    private static final HttpServer CONTROL_PLANE = controlPlane();

    @TempDir
    static Path directory;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-key-file", () -> key().toString());
        registry.add("asf.control-plane-url", () -> "http://127.0.0.1:" + CONTROL_PLANE.getAddress().getPort());
        registry.add("asf.execution-url", () -> "http://127.0.0.1:" + CONTROL_PLANE.getAddress().getPort());
    }

    /** The token "older" stands for a run of a version with write_file and a rule; "newer" for one without. */
    private static RunGrant grant(String token) {
        var older = token.equals("older");
        return new RunGrant(
                new RunId(UUID.randomUUID()),
                1,
                "coder",
                "demo",
                null,
                true,
                older ? List.of("write_file", "read_file") : List.of("run_command"),
                older ? 7 : 9,
                older ? List.of(new ToolRule("write_file", "path", List.of("secret/**"))) : List.of());
    }

    private static HttpServer controlPlane() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                var path = exchange.getRequestURI().getPath();
                var request = exchange.getRequestBody().readAllBytes();
                Object answer;
                if (path.equals("/run-grants")) {
                    answer = grant(JSON.readTree(request).path("token").asString());
                } else {
                    var admission = JSON.readTree(request);
                    ADMISSIONS.add(admission);
                    answer = ToolCallAnswer.denied("denied");
                }
                var body = JSON.writeValueAsBytes(answer);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @AfterAll
    static void stopControlPlane() {
        CONTROL_PLANE.stop(0);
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
    void forgetAdmissions() {
        ADMISSIONS.clear();
    }

    @Test
    void eachRunSeesTheToolsOfItsVersion() {
        assertThat(toolsOf("older")).containsExactlyInAnyOrder("write_file", "read_file");
        assertThat(toolsOf("newer")).containsExactly("run_command");
    }

    @Test
    void eachRunMayCallTheToolsOfItsVersionWithItsLimitAndRules() {
        var write = """
                "name": "write_file", "arguments": {"path": "secret/a", "content": ""}""";

        post("older", "tools/call", write);
        // The gateway denies what the run may not use, and has it recorded.
        post("newer", "tools/call", write);

        assertThat(ADMISSIONS)
                .extracting(
                        admission -> admission.path("limit").asInt(),
                        admission -> admission.path("denialReason").asString())
                .containsExactly(
                        tuple(7, "Denied by the rule on the argument 'path' of write_file: it must not match"
                                + " 'secret/**'"),
                        tuple(9, "The tool 'write_file' is not available to you"));

        ADMISSIONS.clear();
        post("newer", "tools/call", "\"name\": \"run_command\", \"arguments\": {\"command\": \"true\"}");

        assertThat(ADMISSIONS).singleElement().satisfies(admission -> {
            assertThat(admission.path("limit").asInt()).isEqualTo(9);
            assertThat(admission.path("denialReason").isNull()).isTrue();
        });
    }

    private List<String> toolsOf(String token) {
        return JSON.readTree(post(token, "tools/list", ""))
                .path("result")
                .path("tools")
                .valueStream()
                .map(tool -> tool.path("name").asString())
                .toList();
    }

    private String post(String token, String method, String parameters) {
        return RestClient.create("http://localhost:" + port)
                .post()
                .uri("/mcp")
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json, text/event-stream")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"%s\", \"params\": {%s}}"
                        .formatted(method, parameters))
                .exchange((_, response) -> new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
    }
}
