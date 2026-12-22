package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.Objects;

/**
 * What one attempt of a run was given about its repository, without the content. {@code reason} says why it got
 * nothing and is null if it got a pack.
 */
public record ContextPack(
        RunId runId, int attempt, String commit, int estimatedTokens, List<ContextPart> parts, String reason) {

    public ContextPack {
        Objects.requireNonNull(runId, "runId must not be null");
        parts = List.copyOf(parts);
        if (commit == null && reason == null) {
            throw new IllegalArgumentException("A pack needs the commit that it comes from");
        }
    }
}
