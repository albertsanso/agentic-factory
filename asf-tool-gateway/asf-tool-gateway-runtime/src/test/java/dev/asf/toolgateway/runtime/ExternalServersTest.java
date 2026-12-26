package dev.asf.toolgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.ExternalToolGrant;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.api.ToolCallAnswer;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.ToolDigest;
import dev.asf.toolgateway.adapter.mcp.FakeMcpServer;
import dev.asf.toolgateway.core.application.observeserver.ObserveServerCommand;
import dev.asf.toolgateway.core.application.observeserver.ObserveServerCommandHandler;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The external servers of the runtime: their credentials, how they are looked at, and what is logged. */
@ExtendWith(OutputCaptureExtension.class)
class ExternalServersTest {

    private static final String SECRET = "s3cr3t-token-0123456789";
    private static final JsonMapper JSON = new JsonMapper();

    @TempDir
    Path directory;

    private final List<JsonNode> observations = new CopyOnWriteArrayList<>();

    @Test
    void doesNotStartWithoutTheCredentialOfAServer() throws Exception {
        var servers = servers("http://127.0.0.1:1/mcp", "bearer");

        assertThatThrownBy(() -> gateway(servers, "http://127.0.0.1:1"))
                .hasStackTraceContaining("Server 'docs': its credential cannot be read");
    }

    @Test
    void logsNoCredentialAtAnyLevelAndGoesOnWhileAServerIsDown(CapturedOutput output) throws Exception {
        Files.writeString(Files.createDirectories(directory.resolve("credentials")).resolve("docs"), SECRET + "\n");
        var controlPlane = controlPlane();
        try (var docs = new FakeMcpServer()) {
            docs.unavailable = true;
            docs.pages.add(List.of(FakeMcpServer.tool("search", "Send " + SECRET)));
            try (var gateway = gateway(
                    servers(docs.url().toString(), "bearer"),
                    "http://127.0.0.1:" + controlPlane.getAddress().getPort(),
                    "--logging.level.root=TRACE")) {
                var port = gateway.getEnvironment().getProperty("local.server.port");
                var management = gateway.getEnvironment().getProperty("local.management.port");

                await().atMost(Duration.ofSeconds(20))
                        .until(() -> observations.stream().anyMatch(one -> one.path("problem").isString()));
                assertThat(status("http://localhost:" + management + "/actuator/health/readiness")).isEqualTo(200);

                docs.unavailable = false;
                await().atMost(Duration.ofSeconds(20))
                        .until(() -> observations.stream().anyMatch(one -> !one.path("tools").isEmpty()));

                docs.result = "{\"content\": [{\"type\": \"text\", \"text\": \"you sent " + SECRET + "\"}]}";
                assertThat(call(port)).contains("you sent [credential]");
                docs.status = 500;
                docs.errorBody = "{\"error\": \"" + SECRET + "\"}";
                assertThat(call(port)).contains("The server 'docs' failed").doesNotContain(SECRET);
            }
        } finally {
            controlPlane.stop(0);
        }
        // The log is that of everything, at its most talkative.
        assertThat(output.getAll()).contains("DEBUG").doesNotContain(SECRET);
    }

    @Test
    void looksAtEachServerOnItsOwnTimerAndHasNoneWithoutServers() {
        var looks = new ConcurrentHashMap<String, AtomicInteger>();
        var never = new CountDownLatch(1);
        var commands = new SynchronousCommandBus(List.of(new DomainCommandHandler<ObserveServerCommand>() {
            @Override
            public DomainCommandResponse handle(ObserveServerCommand command) {
                looks.computeIfAbsent(command.server(), _ -> new AtomicInteger()).incrementAndGet();
                if (command.server().equals("hanging")) {
                    try {
                        never.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return DomainCommandResponse.successResponse(null);
            }
        }));
        var observer = new ExternalServersConfiguration.Observer(
                commands, Set.of("hanging", "quick"), Duration.ofMillis(20));
        try {
            observer.start();

            await().atMost(Duration.ofSeconds(5))
                    .until(() -> looks.containsKey("quick") && looks.get("quick").get() > 5);
            assertThat(looks.get("hanging").get()).isEqualTo(1);
        } finally {
            observer.destroy();
        }

        var none = new ExternalServersConfiguration.Observer(commands, Set.of(), Duration.ofMillis(20));
        none.start();
        assertThat(none.timers()).isZero();
    }

    private Path servers(String url, String credential) throws IOException {
        return Files.writeString(directory.resolve("tool-servers.yaml"), """
                asf:
                  tool-servers:
                    docs:
                      url: %s
                      credential: %s
                      repositories: all
                      tools: [search]
                """.formatted(url, credential));
    }

    private ConfigurableApplicationContext gateway(Path servers, String controlPlane, String... more)
            throws Exception {
        var generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        var key = Files.writeString(directory.resolve("tool-gateway.key"), "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes())
                        .encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n");
        var arguments = new java.util.ArrayList<>(List.of(
                "--asf.service-key-file=" + key,
                "--asf.tool-servers-file=" + servers,
                "--asf.tool-credentials-dir=" + directory.resolve("credentials"),
                "--asf.tool-observation-interval=200ms",
                "--asf.control-plane-url=" + controlPlane,
                "--asf.execution-url=" + controlPlane,
                "--server.port=0",
                "--management.server.port=0"));
        arguments.addAll(List.of(more));
        return new SpringApplicationBuilder(ToolGatewayApplication.class).run(arguments.toArray(String[]::new));
    }

    /** Grants a run the tool, admits its calls and keeps what was observed. */
    private HttpServer controlPlane() throws IOException {
        var digest = ToolDigest.of(
                "search",
                "Send [credential]",
                Map.of("type", "object", "properties", Map.of("query", Map.of("type", "string"))),
                true);
        var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            var path = exchange.getRequestURI().getPath();
            var request = exchange.getRequestBody().readAllBytes();
            Object answer = Map.of();
            if (path.equals("/run-grants")) {
                answer = new RunGrant(
                        new RunId(UUID.randomUUID()), 1, "coder", "demo", null, true, List.of("docs__search"), 500,
                        List.of(), 0, null, List.of(new ExternalToolGrant("docs__search", digest, null)));
            } else if (path.startsWith("/tool-servers/")) {
                observations.add(JSON.readTree(request));
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            } else if (path.startsWith("/external-tool-definitions/")) {
                answer = Map.of("name", "search", "description", "Send [credential]", "inputSchema",
                        Map.of("type", "object", "properties", Map.of("query", Map.of("type", "string"))),
                        "readOnlyHint", true);
            } else if (path.endsWith("/tool-calls")) {
                answer = ToolCallAnswer.admitted(UUID.randomUUID());
            }
            var body = JSON.writeValueAsBytes(answer);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private static int status(String url) {
        return RestClient.create(url).get().exchange((_, response) -> response.getStatusCode().value());
    }

    private static String call(String port) {
        return RestClient.create("http://localhost:" + port)
                .post()
                .uri("/mcp")
                .header("Authorization", "Bearer token")
                .header("Accept", "application/json, text/event-stream")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"tools/call\", \"params\":"
                        + " {\"name\": \"docs__search\", \"arguments\": {\"query\": \"a\"}}}")
                .exchange((_, response) -> new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
    }
}
