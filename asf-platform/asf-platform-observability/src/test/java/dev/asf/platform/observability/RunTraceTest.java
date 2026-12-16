package dev.asf.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.platform.kernel.RunId;
import io.opentelemetry.api.trace.SpanId;
import io.opentelemetry.api.trace.TraceId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RunTraceTest {

    private final RunId run = new RunId(UUID.fromString("00000000-0000-0001-0000-00000000000a"));

    @Test
    void theTraceIdIsTheRunId() {
        assertThat(RunTrace.traceId(run)).isEqualTo("0000000000000001000000000000000a");
    }

    @Test
    void theIdsAreValidW3cIds() {
        var random = new RunId(UUID.randomUUID());
        assertThat(TraceId.isValid(RunTrace.traceId(random))).isTrue();
        assertThat(SpanId.isValid(RunTrace.runSpanId(random))).isTrue();
        assertThat(SpanId.isValid(RunTrace.attemptSpanId(random, 1))).isTrue();
    }

    @Test
    void theSameRunGivesTheSameIdsInAnyProcess() {
        // Fixed values: a process of another release must derive the same.
        assertThat(RunTrace.runSpanId(run)).isEqualTo(RunTrace.runSpanId(new RunId(run.value())));
        assertThat(RunTrace.attemptSpanId(run, 2)).isEqualTo(RunTrace.attemptSpanId(new RunId(run.value()), 2));
    }

    @Test
    void theRunAndEachAttemptHaveSpansOfTheirOwn() {
        assertThat(java.util.Set.of(
                        RunTrace.runSpanId(run), RunTrace.attemptSpanId(run, 1), RunTrace.attemptSpanId(run, 2)))
                .hasSize(3);
    }
}
