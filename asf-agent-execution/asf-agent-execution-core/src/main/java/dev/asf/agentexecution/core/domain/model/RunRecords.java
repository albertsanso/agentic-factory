package dev.asf.agentexecution.core.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What is stored about one run besides the run itself and its artifacts, for its trace. None of it holds content.
 * {@code requests} are all that left its sandboxes, also the allowed ones.
 */
public record RunRecords(
        Instant requestedAt,
        List<Attempt> attempts,
        List<Call> modelCalls,
        List<ToolCall> toolCalls,
        List<EgressRequest> requests,
        List<Context> contextPacks) {

    public RunRecords {
        attempts = List.copyOf(attempts);
        modelCalls = List.copyOf(modelCalls);
        toolCalls = List.copyOf(toolCalls);
        requests = List.copyOf(requests);
        contextPacks = List.copyOf(contextPacks);
    }

    /** Either time is null if it is not known, or not reached yet. */
    public record Attempt(int attempt, Instant claimedAt, Instant endedAt) {}

    /** A model call. {@code attempt} is null if nothing says which one made it. */
    public record Call(UUID id, Integer attempt, Instant answeredAt, List<ModelUsage> usages, boolean shortened) {

        public Call {
            usages = List.copyOf(usages);
        }
    }

    public record Context(ContextPack pack, Instant recordedAt) {}
}
