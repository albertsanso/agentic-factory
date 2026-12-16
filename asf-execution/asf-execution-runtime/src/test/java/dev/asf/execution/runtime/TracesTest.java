package dev.asf.execution.runtime;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.TimeUnit;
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

    @TempDir
    static Path directory;

    private static Path identities;

    private static synchronized Path identities() {
        if (identities == null) {
            identities = Identities.in(directory);
        }
        return identities;
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-public-keys-dir", () -> identities().resolve("public-keys").toString());
        registry.add("asf.sandbox.container-cli", () -> containerTool().toString());
    }

    /** Answers like a container tool whose container runs every command with exit code 3. */
    private static Path containerTool() {
        try {
            var tool = directory.resolve("tool");
            Files.writeString(tool, """
                    #!/bin/sh
                    case "$1" in
                      exec) echo secret-output; exit 3 ;;
                      *) echo present ;;
                    esac
                    """);
            tool.toFile().setExecutable(true);
            return tool;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    InMemorySpanExporter exporter;

    @Autowired
    SdkTracerProvider tracing;

    @Test
    void theCommandContinuesTheIncomingTraceWithoutWhatItWrote() {
        var caller = TokenIssuer.read(
                ServiceName.TOOL_GATEWAY, identities().resolve("keys/tool-gateway.key"), Clock.systemUTC());
        var result = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestInterceptor(new BearerTokenInterceptor(caller, ServiceName.EXECUTION, Clock.systemUTC()))
                .build()
                .post()
                .uri("/sandboxes/00000000-0000-0000-0000-000000000001/1/commands")
                .header("traceparent", TRACEPARENT)
                .header("baggage", BAGGAGE)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"arguments": ["cat", "secret-argument"], "timeout": "PT5S", "maxOutputBytes": 1000}""")
                .retrieve()
                .body(String.class);
        assertThat(result).contains("secret-output");

        var spans = spans();
        var command = spans.stream()
                .filter(span -> span.getName().equals("sandbox command"))
                .findFirst()
                .orElseThrow();
        assertThat(command.getAttributes().get(Telemetry.EXIT_CODE)).isEqualTo(3);
        assertThat(command.getAttributes().get(Telemetry.OUTPUT_SIZE)).isEqualTo("secret-output\n".length());
        assertThat(command.getAttributes().get(Telemetry.WORK_ITEM_ID)).isEqualTo("item-1");
        var request = spans.stream()
                .filter(span -> span.getSpanId().equals(command.getParentSpanId()))
                .findFirst()
                .orElseThrow();
        assertThat(request.getParentSpanId()).isEqualTo(CALLER_SPAN);
        assertThat(spans.toString()).doesNotContain("secret");
    }

    private List<SpanData> spans() {
        tracing.forceFlush().join(10, TimeUnit.SECONDS);
        return exporter.getFinishedSpanItems().stream()
                .filter(span -> span.getTraceId().equals(TRACE_ID))
                .toList();
    }
}
