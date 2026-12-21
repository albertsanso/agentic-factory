package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import dev.asf.platform.observability.Telemetry;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {"management.server.port=0", "asf.llm.heartbeat-interval=200ms"})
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

    /** Stands in for both Claude and the control plane. */
    private static final HttpServer OTHERS = others();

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
    static void claude() {
        System.setProperty("anthropic.apiKey", "secret-key");
        System.setProperty("anthropic.baseUrl", "http://127.0.0.1:" + OTHERS.getAddress().getPort());
    }

    @AfterAll
    static void cleanUp() {
        System.clearProperty("anthropic.apiKey");
        System.clearProperty("anthropic.baseUrl");
        OTHERS.stop(0);
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-public-keys-dir", () -> identities().resolve("public-keys").toString());
        registry.add("asf.service-key-file", () -> identities().resolve("keys/llm-gateway.key").toString());
        registry.add("asf.llm.prices-file", () -> "../../config/model-prices.yaml");
        registry.add("asf.control-plane-url", () -> "http://127.0.0.1:" + OTHERS.getAddress().getPort());
    }

    private static HttpServer others() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                var request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (request.contains("slow-prompt")) {
                    try {
                        Thread.sleep(700);
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                }
                var path = exchange.getRequestURI().getPath();
                if (path.equals("/v1/messages")) {
                    respond(exchange, "text/event-stream", answer());
                } else if (path.endsWith("/budget-checks")) {
                    respond(exchange, "application/json", """
                            {"runBudgetUsd": 6, "runCostUsd": 0, "workItemBudgetUsd": 40, "workItemCostUsd": 0,\
                             "model": "claude-opus-5-5", "effort": "high"}""");
                } else {
                    exchange.sendResponseHeaders(204, -1);
                    exchange.close();
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String type, String text)
            throws IOException {
        var body = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private static String answer() {
        return event("message_start", """
                        "message": {"id": "msg_1", "type": "message", "role": "assistant", "model": "claude-opus-5-5",\
                         "content": [], "stop_reason": null, "stop_sequence": null,\
                         "usage": {"input_tokens": 10, "output_tokens": 1}}""")
                + event("content_block_start", """
                        "index": 0, "content_block": {"type": "text", "text": ""}""")
                + event("content_block_delta", """
                        "index": 0, "delta": {"type": "text_delta", "text": "secret-answer"}""")
                + event("content_block_stop", """
                        "index": 0""")
                + event("message_delta", """
                        "delta": {"stop_reason": "end_turn"}, "usage": {"output_tokens": 20}""")
                + event("message_stop", null);
    }

    private static String event(String type, String fields) {
        return "event: %s\ndata: {\"type\": \"%s\"%s}\n\n"
                .formatted(type, type, fields == null ? "" : ", " + fields);
    }

    @LocalServerPort
    int port;

    @Autowired
    InMemorySpanExporter exporter;

    @Autowired
    SdkTracerProvider tracing;

    @Test
    void theCallToClaudeContinuesTheIncomingTraceWithoutPromptOrAnswer() {
        var caller = TokenIssuer.read(
                ServiceName.AGENT_WORKER, identities().resolve("keys/agent-worker.key"), Clock.systemUTC());
        var answer = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestInterceptor(new BearerTokenInterceptor(caller, ServiceName.LLM_GATEWAY, Clock.systemUTC()))
                .build()
                .post()
                .uri("/completions")
                .header("traceparent", TRACEPARENT)
                .header("baggage", BAGGAGE)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"runId": {"value": "00000000-0000-0000-0000-000000000001"}, "system": "secret-system",\
                         "conversation": [{"user": "secret-prompt"}], "tools": [],\
                         "outputSchema": {"type": "object"}}""")
                .retrieve()
                .body(String.class);
        assertThat(answer).contains("secret-answer");

        var spans = spans(TRACE_ID);
        var claude = spans.stream()
                .filter(span -> span.getName().equals("chat claude-opus-5-5"))
                .findFirst()
                .orElseThrow();
        assertThat(claude.getAttributes().get(Telemetry.MODEL)).isEqualTo("claude-opus-5-5");
        assertThat(claude.getAttributes().get(Telemetry.INPUT_TOKENS)).isEqualTo(10);
        assertThat(claude.getAttributes().get(Telemetry.OUTPUT_TOKENS)).isEqualTo(20);
        assertThat(claude.getAttributes().get(Telemetry.COST_USD)).isPositive();
        assertThat(claude.getAttributes().get(Telemetry.WORK_ITEM_ID)).isEqualTo("item-1");
        var request = spans.stream()
                .filter(span -> span.getSpanId().equals(claude.getParentSpanId()))
                .findFirst()
                .orElseThrow();
        assertThat(request.getParentSpanId()).isEqualTo(CALLER_SPAN);
        assertThat(spans.toString()).doesNotContain("secret");
    }

    @Test
    void theSpanOfASlowCallStillBelongsToTheTraceOfTheRequest() {
        var trace = "fedcba9876543210fedcba9876543210";
        var caller = TokenIssuer.read(
                ServiceName.AGENT_WORKER, identities().resolve("keys/agent-worker.key"), Clock.systemUTC());
        var answer = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestInterceptor(new BearerTokenInterceptor(caller, ServiceName.LLM_GATEWAY, Clock.systemUTC()))
                .build()
                .post()
                .uri("/completions")
                .header("traceparent", "00-" + trace + "-" + CALLER_SPAN + "-01")
                .header("Accept", "text/event-stream, application/json")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"runId": {"value": "00000000-0000-0000-0000-000000000002"}, "system": "system",\
                         "conversation": [{"user": "slow-prompt"}], "tools": [],\
                         "outputSchema": {"type": "object"}}""")
                .retrieve()
                .body(String.class);
        assertThat(answer).startsWith(": heartbeat").contains("event: completion");

        var spans = spans(trace);
        var claude = spans.stream()
                .filter(span -> span.getName().equals("chat claude-opus-5-5"))
                .findFirst()
                .orElseThrow();
        assertThat(spans)
                .anyMatch(span -> span.getSpanId().equals(claude.getParentSpanId())
                        && span.getParentSpanId().equals(CALLER_SPAN));
    }

    private List<SpanData> spans(String trace) {
        tracing.forceFlush().join(10, TimeUnit.SECONDS);
        return exporter.getFinishedSpanItems().stream()
                .filter(span -> span.getTraceId().equals(trace))
                .toList();
    }
}
