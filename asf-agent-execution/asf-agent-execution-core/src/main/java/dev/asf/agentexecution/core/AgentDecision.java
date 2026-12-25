package dev.asf.agentexecution.core;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Something about agent versions that waits for an operator since {@code since}. What does not apply to its kind is
 * null: {@code canaryId} and {@code workItems}, the number that counts, for canaries, {@code exceeded}, a
 * {@code CanaryLimit}, for one that fell back, and {@code publishedBy} and {@code additionalTools} for a version.
 */
public record AgentDecision(
        Kind kind,
        String role,
        String version,
        Instant since,
        UUID canaryId,
        Integer workItems,
        String exceeded,
        String publishedBy,
        List<String> additionalTools) {

    public enum Kind {
        /** A running canary with enough work items to be judged: release its version or withdraw it. */
        CANARY_READY,
        /** A canary that ended by itself, and nothing was decided about its role since. */
        CANARY_FELL_BACK,
        /** A version with more tools, which a second operator must approve or decline. */
        VERSION_WAITS
    }
}
