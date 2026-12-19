package dev.asf.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.platform.kernel.RunId;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.SpanId;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FinishedSpansTest {

    private final InMemorySpanExporter exporter = InMemorySpanExporter.create();
    private final FinishedSpans spans = new FinishedSpans(exporter, Resource.getDefault());
    private final RunId run = new RunId(UUID.randomUUID());

    @Test
    void writesTheRunAndItsAttemptWithTheirDerivedIdsAndTimes() {
        var queued = Instant.parse("2026-12-16T10:00:00.000000001Z");
        var claimed = queued.plusSeconds(2);
        var ended = claimed.plusSeconds(60);

        spans.attempt(run, 1, claimed, ended, true, Attributes.of(Telemetry.RUN_ATTEMPT, "1"));
        spans.run(run, queued, ended, false, Attributes.of(Telemetry.STAGE, "implement"));

        var written = exporter.getFinishedSpanItems();
        assertThat(written).extracting(span -> span.getName()).containsExactly("attempt", "run");
        var attempt = written.get(0);
        var whole = written.get(1);
        assertThat(attempt.getTraceId()).isEqualTo(RunTrace.traceId(run));
        assertThat(attempt.getSpanId()).isEqualTo(RunTrace.attemptSpanId(run, 1));
        assertThat(attempt.getParentSpanId()).isEqualTo(RunTrace.runSpanId(run));
        assertThat(attempt.getStartEpochNanos()).isEqualTo(claimed.getEpochSecond() * 1_000_000_000L + 1);
        assertThat(attempt.getEndEpochNanos()).isEqualTo(ended.getEpochSecond() * 1_000_000_000L + 1);
        assertThat(attempt.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(attempt.getAttributes().get(Telemetry.RUN_ATTEMPT)).isEqualTo("1");
        assertThat(whole.getSpanId()).isEqualTo(RunTrace.runSpanId(run));
        assertThat(whole.getParentSpanId()).isEqualTo(SpanId.getInvalid());
        assertThat(whole.getStatus().getStatusCode()).isEqualTo(StatusCode.UNSET);
        assertThat(whole.getAttributes().get(Telemetry.STAGE)).isEqualTo("implement");
    }
}
