package dev.asf.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.registry.otlp.OtlpMeterRegistry;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

@ExtendWith(OutputCaptureExtension.class)
class ExportTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class Application {}

    private final ConcurrentLinkedQueue<String> received = new ConcurrentLinkedQueue<>();
    private HttpServer collector;

    @BeforeEach
    void startCollector() throws IOException {
        collector = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        collector.createContext("/", exchange -> {
            received.add(exchange.getRequestURI().getPath());
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        collector.start();
    }

    @AfterEach
    void stopCollector() {
        collector.stop(0);
    }

    @Test
    void exportsNothingWithoutACollector(CapturedOutput output) {
        try (var context = start()) {
            assertThat(context.getBeansOfType(SpanExporter.class)).isEmpty();
            assertThat(context.getBeansOfType(OtlpMeterRegistry.class)).isEmpty();
            record(context);
        }
        assertThat(received).isEmpty();
        assertThat(output).doesNotContain("4318");
    }

    @Test
    void sendsTracesAndMetricsToTheCollector() {
        var url = "http://127.0.0.1:" + collector.getAddress().getPort() + "/";
        try (var context = start("--ASF_OTLP_ENDPOINT=" + url)) {
            record(context);
        }
        // Both are flushed when the process stops.
        assertThat(received).contains("/v1/traces", "/v1/metrics").doesNotContain("/v1/logs");
    }

    @Test
    void putsTheTraceAndSpanIdInEachLogLine(CapturedOutput output) {
        try (var context = start()) {
            try (var _ = context.getBean(Spans.class).open("logged")) {
                var current = io.opentelemetry.api.trace.Span.current().getSpanContext();
                LoggerFactory.getLogger(ExportTest.class).info("inside the span");
                assertThat(output.getOut().lines().filter(line -> line.contains("inside the span")))
                        .singleElement()
                        .asString()
                        .contains(current.getTraceId())
                        .contains(current.getSpanId());
            }
        }
    }

    private static void record(ConfigurableApplicationContext context) {
        context.getBean(Spans.class).open("work").close();
        context.getBean(MeterRegistry.class).counter("asf.test").increment();
    }

    private static ConfigurableApplicationContext start(String... arguments) {
        var all = new ArrayList<>(List.of("--spring.application.name=test"));
        all.addAll(List.of(arguments));
        return new SpringApplicationBuilder(Application.class)
                .web(WebApplicationType.NONE)
                .run(all.toArray(String[]::new));
    }
}
