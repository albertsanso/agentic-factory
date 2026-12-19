package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One model call of a run that the provider answered. The caller makes {@code callId} and repeats it when it
 * reports the call again.
 */
public record ModelCallUsage(
        UUID callId,
        RunId runId,
        Instant answeredAt,
        List<Attempt> usages,
        List<Redaction> redactions,
        Content content) {

    /** A report from a gateway that does not name redactions has none, and one that sends no content has none. */
    public ModelCallUsage {
        redactions = redactions == null ? List.of() : List.copyOf(redactions);
    }

    public ModelCallUsage(UUID callId, RunId runId, Instant answeredAt, List<Attempt> usages) {
        this(callId, runId, answeredAt, usages, List.of(), null);
    }

    public ModelCallUsage(
            UUID callId, RunId runId, Instant answeredAt, List<Attempt> usages, List<Redaction> redactions) {
        this(callId, runId, answeredAt, usages, redactions, null);
    }

    /**
     * What the call said, for the transcript of an attempt. {@code firstTurn} is the index in the conversation of
     * the first turn that {@code body} holds. {@code body} is JSON that the control plane stores as it is, never
     * reads, and never puts in an event; it is null if {@code omitted}, the reason, is set.
     */
    public record Content(int attempt, int firstTurn, String omitted, String body) {}

    /**
     * Something that was replaced by a placeholder before the call left the factory, never its value.
     * {@code place} is the ID of the tool call whose result held it, or {@code prompt}.
     */
    public record Redaction(String place, String kind) {}

    /**
     * What one model that attempted the call used. {@code inputTokens} are those that no cache served or took.
     * {@code costUsd} is null if the model had no price.
     */
    public record Attempt(
            String model,
            long inputTokens,
            long cacheWrite5mTokens,
            long cacheWrite1hTokens,
            long cacheReadTokens,
            long outputTokens,
            BigDecimal costUsd) {}
}
