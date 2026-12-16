package dev.asf.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.platform.kernel.RunId;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class SpansTest {

    private final InMemoryTelemetry telemetry = new InMemoryTelemetry();
    private final RunId run = new RunId(UUID.randomUUID());
    private final RunIdentity identity = new RunIdentity("item-1", "implement", "coder");

    @Test
    void spansOfOneRunInDifferentThreadsShareItsTraceAndNameTheDerivedParent() throws Exception {
        try (var threads = Executors.newFixedThreadPool(2)) {
            for (var name : new String[] {"first", "second"}) {
                threads.submit(() -> {
                            try (var span = telemetry.spans.openInAttempt(name, run, 2, identity)) {
                                telemetry.spans.open(name + " child").close();
                            }
                        })
                        .get();
            }
        }

        var spans = telemetry.exporter.getFinishedSpanItems();
        assertThat(spans).hasSize(4).allSatisfy(span -> {
            assertThat(span.getTraceId()).isEqualTo(RunTrace.traceId(run));
            assertThat(span.getAttributes().get(Telemetry.WORK_ITEM_ID)).isEqualTo("item-1");
            assertThat(span.getAttributes().get(Telemetry.RUN_ID)).isEqualTo(run.value().toString());
            assertThat(span.getAttributes().get(Telemetry.RUN_ATTEMPT)).isEqualTo("2");
            assertThat(span.getAttributes().get(Telemetry.STAGE)).isEqualTo("implement");
            assertThat(span.getAttributes().get(Telemetry.AGENT_ROLE)).isEqualTo("coder");
        });
        assertThat(spans.stream().filter(span -> !span.getName().endsWith("child")))
                .extracting(SpanData::getParentSpanId)
                .containsOnly(RunTrace.attemptSpanId(run, 2));
        assertThat(spans.stream().filter(span -> span.getName().equals("first child")))
                .extracting(SpanData::getParentSpanId)
                .containsExactly(named("first").getSpanId());
    }

    private SpanData named(String name) {
        return telemetry.exporter.getFinishedSpanItems().stream()
                .filter(span -> span.getName().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
