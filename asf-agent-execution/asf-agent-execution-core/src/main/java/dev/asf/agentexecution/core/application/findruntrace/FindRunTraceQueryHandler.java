package dev.asf.agentexecution.core.application.findruntrace;

import dev.asf.agentexecution.core.Replayability;
import dev.asf.agentexecution.core.RunTrace;
import dev.asf.agentexecution.core.domain.port.Replays;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTraceReader;
import dev.asf.agentexecution.core.domain.port.TranscriptRepository;
import dev.asf.knowledge.api.ArtifactStore;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRunTraceQueryHandler extends DomainQueryHandler<FindRunTraceQuery, RunTrace> {

    private final RunRepository runs;
    private final RunTraceReader records;
    private final ArtifactStore artifacts;
    private final TranscriptRepository transcripts;
    private final Clock clock;
    private final Duration retention;
    private final Replayability replayability;
    private final Replays replays;

    public FindRunTraceQueryHandler(
            RunRepository runs,
            RunTraceReader records,
            ArtifactStore artifacts,
            TranscriptRepository transcripts,
            Clock clock,
            Duration retention,
            Replayability replayability,
            Replays replays) {
        this.replayability = replayability;
        this.replays = replays;
        this.transcripts = transcripts;
        this.retention = retention;
        this.runs = runs;
        this.records = records;
        this.artifacts = artifacts;
        this.clock = clock;
    }

    @Override
    public DomainQueryResponse<RunTrace> handle(FindRunTraceQuery query) {
        var run = runs.find(query.runId());
        if (run.isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        var now = clock.instant();
        var stored = records.read(query.runId());
        var trace = RunTrace.of(
                run.get(),
                stored,
                artifacts.ofRun(query.runId()),
                transcripts.ended(run.get().task().workItemId(), now.minus(retention)),
                now);
        var unavailable = replayability.of(run.get(), stored.contextPacks()) instanceof Replayability.Answer.Refused(
                        var reason)
                ? reason
                : null;
        return DomainQueryResponse.sucessResponse(trace.withReplays(
                replays.of(query.runId()).stream()
                        .map(one -> new RunTrace.Replay(
                                one.runId().value(), one.status().name(), one.requestedAt(), one.requestedBy()))
                        .toList(),
                unavailable));
    }
}
