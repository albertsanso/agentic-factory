package dev.asf.toolgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.RunGrant;
import java.util.stream.IntStream;
import java.util.concurrent.Executors;
import java.util.concurrent.Callable;
import java.util.Map;
import dev.asf.toolgateway.adapter.mcp.FakeMcpServer;
import dev.asf.platform.kernel.ToolDigest;
import dev.asf.agentexecution.api.ExternalToolGrant;
import dev.asf.agentexecution.api.ExternalToolDefinition;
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

    private static final FakeMcpServer DOCS = docs();

    private static final HttpServer CONTROL_PLANE = controlPlane();

    @TempDir
    static Path directory;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.tool-servers-file", () -> servers().toString());
        registry.add("asf.tool-credentials-dir", () -> directory.toString());
        registry.add("asf.service-key-file", () -> key().toString());
        registry.add("asf.control-plane-url", () -> "http://127.0.0.1:" + CONTROL_PLANE.getAddress().getPort());
        registry.add("asf.execution-url", () -> "http://127.0.0.1:" + CONTROL_PLANE.getAddress().getPort());
    }

    private static FakeMcpServer docs() {
        try {
            var server = new FakeMcpServer();
            server.pages.add(List.of(FakeMcpServer.tool("search", "Searches"), FakeMcpServer.tool("get_page", "Reads")));
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path servers() {
        try {
            return Files.writeString(directory.resolve("tool-servers.yaml"), """
                    asf:
                      tool-servers:
                        docs:
                          url: %s
                          repositories: all
                          tools: [search, get_page]
                    """.formatted(DOCS.url()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Two definitions of the search tool, as approved one after the other. */
    private static Map<String, Object> definition(String description) {
        return Map.of("type", "object", "properties", Map.of("query", Map.of("type", "string")));
    }

    private static String digest(String description) {
        return ToolDigest.of("search", description, definition(description), true);
    }

    /** The tokens "offered" and "exchanged" get a definition of docs__search, "withheld" gets none. */
    private static RunGrant externalGrant(String token) {
        var offers = switch (token) {
            case "offered" -> List.of(new ExternalToolGrant("docs__search", digest("Searches"), null));
            case "exchanged" -> List.of(new ExternalToolGrant("docs__search", digest("Searches anew"), null));
            case "withheld" -> List.of(new ExternalToolGrant("docs__search", null, "It waits for approval"));
            default -> List.of(new ExternalToolGrant("docs__get_page", null, "Its approval was withdrawn"));
        };
        return new RunGrant(
                new RunId(UUID.randomUUID()), 1, "coder", "demo", null, true,
                offers.stream().map(ExternalToolGrant::name).toList(), 500, List.of(), 0, null, offers);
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
                    var token = JSON.readTree(request).path("token").asString();
                    answer = token.equals("older") || token.equals("newer") ? grant(token) : externalGrant(token);
                } else if (path.startsWith("/external-tool-definitions/")) {
                    var description = path.endsWith(digest("Searches")) ? "Searches" : "Searches anew";
                    answer = new ExternalToolDefinition("search", description, definition(description), true);
                } else if (path.startsWith("/tool-servers/")) {
                    exchange.sendResponseHeaders(204, -1);
                    exchange.close();
                    return;
                } else {
                    var admission = JSON.readTree(request);
                    ADMISSIONS.add(admission);
                    answer = admission.path("denialReason").isNull() && admission.path("tool").asString().contains("__")
                            ? ToolCallAnswer.admitted(UUID.randomUUID())
                            : ToolCallAnswer.denied(admission.path("denialReason").asString("denied"));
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
        DOCS.close();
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

    @Test
    void offersAnExternalToolAsTheGrantOfEachRunSays() {
        assertThat(toolsOf("offered")).containsExactly("docs__search");
        assertThat(toolsOf("withheld")).isEmpty();
        assertThat(post("offered", "tools/list", "")).contains("Searches");

        var found = post("offered", "tools/call", SEARCH);
        var refused = post("withheld", "tools/call", SEARCH);

        assertThat(found).contains("found").contains("\"isError\":false");
        assertThat(refused).contains("is withheld: It waits for approval").contains("\"isError\":true");
    }

    /** As after a restart: nothing is registered when the call of a withheld tool arrives. */
    @Test
    void answersACallOfAWithheldToolThatItHasNeverRegistered() {
        var refused = post("unseen", "tools/call", "\"name\": \"docs__get_page\", \"arguments\": {}");

        assertThat(refused)
                .contains("is withheld: Its approval was withdrawn")
                .contains("\"isError\":true");
        assertThat(toolsOf("unseen")).isEmpty();
    }

    @Test
    void findsTheToolOfEveryCallWhileItsDefinitionIsExchanged() throws Exception {
        try (var threads = Executors.newFixedThreadPool(16)) {
            var answers = threads.invokeAll(IntStream.range(0, 400)
                    .<Callable<String>>mapToObj(
                            i -> () -> post(i % 2 == 0 ? "offered" : "exchanged", "tools/call", SEARCH))
                    .toList());
            for (var answer : answers) {
                assertThat(answer.get()).contains("\"isError\":");
            }
        }
    }

    private static final String SEARCH = "\"name\": \"docs__search\", \"arguments\": {\"query\": \"a\"}";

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
