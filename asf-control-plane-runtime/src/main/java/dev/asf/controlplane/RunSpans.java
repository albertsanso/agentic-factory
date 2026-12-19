package dev.asf.controlplane;

import dev.asf.agentexecution.core.domain.model.AttemptOutcome;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.platform.observability.FinishedSpans;
import dev.asf.platform.observability.RunIdentity;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.common.Attributes;
import java.time.Instant;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes the traces of runs. The control plane does it, and not the worker: it holds the times, survives a dead
 * worker and is trusted.
 */
class RunSpans implements RunTimeline {

    private static final Logger log = LoggerFactory.getLogger(RunSpans.class);

    private final Spans spans;
    private final FinishedSpans finished;

    RunSpans(Spans spans, FinishedSpans finished) {
        this.spans = spans;
        this.finished = finished;
    }

    @Override
    public void attemptEnded(Run run, int attempt, Instant start, Instant end, AttemptOutcome outcome) {
        if (start == null) {
            return;
        }
        var failed = outcome == AttemptOutcome.FAILED || outcome == AttemptOutcome.LEASE_LOST;
        write(run, () -> finished.attempt(
                run.id(),
                attempt,
                start,
                end,
                failed,
                attributes(run)
                        .put(Telemetry.RUN_ATTEMPT, Integer.toString(attempt))
                        .put(Telemetry.ATTEMPT_OUTCOME, outcome.name())
                        .build()));
    }

    @Override
    public void runEnded(Run run, Instant end) {
        if (run.queuedAt() == null) {
            return;
        }
        write(run, () -> finished.run(
                run.id(),
                run.queuedAt(),
                end,
                run.status() == RunStatus.FAILED,
                attributes(run).put(Telemetry.RUN_STATUS, run.status().name()).build()));
    }

    @Override
    public <T> T inAttempt(Run run, Step step, Supplier<T> work) {
        var task = run.task();
        var name = step == Step.CLAIM ? Telemetry.CLAIM_SPAN : Telemetry.REPORT_SPAN;
        var identity = new RunIdentity(task.workItemId().value().toString(), task.stage(), task.agentRole());
        try (var span = spans.openInAttempt(name, run.id(), run.attempt(), identity)) {
            try {
                return work.get();
            } catch (RuntimeException e) {
                span.fail(e);
                throw e;
            }
        }
    }

    private static AttributesBuilder attributes(Run run) {
        return Attributes.builder()
                .put(Telemetry.WORK_ITEM_ID, run.task().workItemId().value().toString())
                .put(Telemetry.RUN_ID, run.id().value().toString())
                .put(Telemetry.STAGE, run.task().stage())
                .put(Telemetry.AGENT_ROLE, run.task().agentRole());
    }

    /** A trace that cannot be written must not fail what was done. */
    private static void write(Run run, Runnable span) {
        try {
            span.run();
        } catch (RuntimeException e) {
            log.warn("No span for run {}: {}", run.id().value(), e.toString());
        }
    }
}
