package dev.asf.toolgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.api.ToolCallAnswer;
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
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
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
import tools.jackson.databind.json.JsonMapper;

/** A control plane of which a replica is lost while it answers: the next answers come from another one. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@DirtiesContext
class LostReplicaTest {

    private static final JsonMapper JSON = new JsonMapper();

    private static final ConcurrentLinkedQueue<String> CALLS = new ConcurrentLinkedQueue<>();

    /** How many of the next questions of each kind get no answer, though the replica received them. */
    private static final AtomicInteger LOST_GRANTS = new AtomicInteger();

    private static final AtomicInteger LOST_ADMISSIONS = new AtomicInteger();

    /** The IDs that the ledger has admitted. */
    private static final ConcurrentLinkedQueue<String> ADMITTED = new ConcurrentLinkedQueue<>();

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
                var path = exchange.getRequestURI().getPath();
                CALLS.add(path);
                if (path.equals("/run-grants")) {
                    if (LOST_GRANTS.getAndDecrement() > 0) {
                        exchange.close();
                        return;
                    }
                    var body = JSON.writeValueAsBytes(
                            new RunGrant(new RunId(UUID.randomUUID()), 1, "coder", "demo", null, true,
                                    List.of("read_file"), 500, List.of()));
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                } else if (path.endsWith("/tool-calls")) {
                    var callId = JSON.readTree(exchange.getRequestBody().readAllBytes()).path("callId");
                    var known = callId.isString() && ADMITTED.contains(callId.asString());
                    ADMITTED.add(callId.isString() ? callId.asString() : "none");
                    if (LOST_ADMISSIONS.getAndDecrement() > 0) {
                        exchange.close();
                        return;
                    }
                    var body = JSON.writeValueAsBytes(known
                            ? ToolCallAnswer.unknown()
                            : ToolCallAnswer.denied("a refusal of the ledger"));
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                } else {
                    exchange.sendResponseHeaders(500, -1);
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

    @BeforeEach
    void forget() {
        CALLS.clear();
        ADMITTED.clear();
        LOST_GRANTS.set(0);
        LOST_ADMISSIONS.set(0);
    }

    private String call(String meta) {
        return RestClient.create("http://localhost:" + port)
                .post()
                .uri("/mcp")
                .header("Authorization", "Bearer token")
                .header("Accept", "application/json, text/event-stream")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"jsonrpc": "2.0", "id": 1, "method": "tools/call",\
                         "params": {"name": "read_file", "arguments": {"path": "README.md"}%s}}""".formatted(meta))
                .exchange((_, response) -> response.getStatusCode().value() + " "
                        + new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
    }

    private static long asked(String end) {
        return CALLS.stream().filter(path -> path.endsWith(end)).count();
    }

    private static final String WITH_ID = ", \"_meta\": {\"asf/call-id\": \"toolu_1\"}";

    @Test
    void asksAgainWhoTheRunIs() {
        LOST_GRANTS.set(2);

        assertThat(call(WITH_ID)).startsWith("200").contains("a refusal of the ledger");
        assertThat(asked("/run-grants")).isEqualTo(3);
        // The refusal is final.
        assertThat(asked("/tool-calls")).isOne();
    }

    @Test
    void aCallWhoseAdmissionWasLostIsAnsweredAsUnknownAndDoesNotRun() {
        LOST_ADMISSIONS.set(1);

        // A result for the agent, which goes on, and not an error that ends the attempt.
        assertThat(call(WITH_ID)).startsWith("200").contains("\"isError\":true").contains("\"result\"");
        assertThat(ADMITTED).containsExactly("toolu_1", "toolu_1");
        assertThat(CALLS).noneMatch(path -> path.startsWith("/sandboxes"));
    }

    @Test
    void aCallWithoutAnIdIsNotAskedForAgain() {
        LOST_ADMISSIONS.set(1);

        assertThat(call("")).contains("\"error\"").doesNotContain("\"result\"");
        assertThat(asked("/tool-calls")).isOne();
    }
}
