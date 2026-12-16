package dev.asf.toolgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.api.ToolCallAnswer;
import dev.asf.execution.api.CommandResult;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.observability.Telemetry;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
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

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
@Import(TracesTest.Exported.class)
@DirtiesContext
class TracesTest {

    @TestConfiguration
    static class Exported {

        @Bean
        InMemorySpanExporter spans() {
            return InMemorySpanExporter.create();
        }
    }

    private static final String TRACE_ID = "0123456789abcdef0123456789abcdef";
    private static final String CALLER_SPAN = "0123456789abcdef";
    private static final String TRACEPARENT = "00-" + TRACE_ID + "-" + CALLER_SPAN + "-01";
    private static final String BAGGAGE = "asf.work_item.id=item-1,asf.run.id=run-1";

    private static final JsonMapper JSON = new JsonMapper();

    /** The headers of the calls that the gateway makes. */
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
                CALLS.add(path + " " + exchange.getRequestHeaders().getFirst("traceparent") + " "
                        + exchange.getRequestHeaders().getFirst("baggage"));
                if (path.endsWith("/outcome")) {
                    exchange.sendResponseHeaders(204, -1);
                    exchange.close();
                    return;
                }
                Object answer = new CommandResult(0, "secret-content", "", false, false);
                if (path.equals("/run-grants")) {
                    answer = new RunGrant(new RunId(UUID.randomUUID()), 1, "coder", "demo", null, true);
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

    @Autowired
    InMemorySpanExporter exporter;

    @Autowired
    SdkTracerProvider tracing;

    @Test
    void theToolCallContinuesTheIncomingTraceWithoutItsContent() {
        var answer = RestClient.create("http://localhost:" + port)
                .post()
                .uri("/mcp")
                .header("Authorization", "Bearer secret-token")
                .header("traceparent", TRACEPARENT)
                .header("baggage", BAGGAGE)
                .header("Accept", "application/json, text/event-stream")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"jsonrpc": "2.0", "id": 1, "method": "tools/call",\
                         "params": {"name": "read_file", "arguments": {"path": "secret-argument"}}}""")
                .retrieve()
                .body(String.class);
        assertThat(answer).contains("secret-content");

        var spans = spans();
        var tool = spans.stream()
                .filter(span -> span.getName().equals("tool call"))
                .findFirst()
                .orElseThrow();
        assertThat(tool.getAttributes().get(Telemetry.TOOL_NAME)).isEqualTo("read_file");
        assertThat(tool.getAttributes().get(Telemetry.RESULT_SIZE)).isEqualTo("secret-content".length());
        assertThat(tool.getAttributes().get(Telemetry.WORK_ITEM_ID)).isEqualTo("item-1");
        var request = spans.stream()
                .filter(span -> span.getSpanId().equals(tool.getParentSpanId()))
                .findFirst()
                .orElseThrow();
        assertThat(request.getParentSpanId()).isEqualTo(CALLER_SPAN);
        // The execution process is called in the same trace, and is told what the run is.
        assertThat(CALLS.stream().filter(call -> call.startsWith("/sandboxes/")))
                .singleElement()
                .asString()
                .contains(TRACE_ID)
                .contains("asf.work_item.id=item-1");
        assertThat(spans.toString()).doesNotContain("secret");
    }

    private List<SpanData> spans() {
        tracing.forceFlush().join(10, TimeUnit.SECONDS);
        return exporter.getFinishedSpanItems().stream()
                .filter(span -> span.getTraceId().equals(TRACE_ID))
                .toList();
    }
}
