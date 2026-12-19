package dev.asf.agentexecution.core;

import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The conversation of a run, attempt by attempt, each in the order of the conversation. */
public record Transcript(RunId runId, List<AttemptTranscript> attempts) {

    public record AttemptTranscript(int attempt, List<Entry> entries) {}

    /** {@code content} is JSON, null if {@code omitted}, the reason, is set. */
    public record Entry(
            UUID callId, Instant answeredAt, int firstTurn, String omitted, String sha256, String content) {}
}
