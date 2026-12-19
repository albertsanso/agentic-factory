package dev.asf.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.Test;

class WithoutMessagesTest {

    @Test
    void exportsTheTypeOfAFailureButNotWhatItSaysAbout() {
        var exporter = InMemorySpanExporter.create();
        // Not closed: that would empty the exporter.
        var tracing = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(new WithoutMessages(exporter)))
                .build();
        var span = tracing.get("test").spanBuilder("failing").startSpan();
        span.recordException(new IllegalStateException("400 Bad Request: the secret prompt"));
        span.setStatus(StatusCode.ERROR, "the secret prompt");
        span.end();

        var exported = exporter.getFinishedSpanItems().getFirst();
        assertThat(exported.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(exported.getEvents()).singleElement().satisfies(event -> assertThat(event.getAttributes().asMap())
                .hasSize(1)
                .containsValue("java.lang.IllegalStateException"));
        assertThat(exported.getStatus().getDescription() + exported.getEvents()).doesNotContain("secret");
    }
}
