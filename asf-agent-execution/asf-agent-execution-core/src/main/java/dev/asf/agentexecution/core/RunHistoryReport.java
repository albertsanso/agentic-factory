package dev.asf.agentexecution.core;

import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What is known about the runs of one work item, for audit: which agent version ran, what it called and what it
 * produced. It holds no content: not what was said, nor tool arguments and results, only hashes and sizes.
 */
public record RunHistoryReport(List<Run> runs) {

    public RunHistoryReport {
        runs = List.copyOf(runs);
    }

    /** Oldest first. {@code attempts} is how many attempts began, {@code task} the task of a plan or null. {@code resolvesConflict} if it
     * did not do that task but resolved the conflict of its changes. */
    public record Run(
            RunId runId,
            String stage,
            String agentRole,
            String agentVersion,
            String status,
            int attempts,
            Instant requestedAt,
            List<ModelCall> modelCalls,
            List<ToolCall> toolCalls,
            List<Artifact> artifacts,
            String task,
            boolean resolvesConflict) {

        public Run {
            modelCalls = List.copyOf(modelCalls);
            toolCalls = List.copyOf(toolCalls);
            artifacts = List.copyOf(artifacts);
        }

        public Run withArtifacts(List<Artifact> produced) {
            return new Run(runId, stage, agentRole, agentVersion, status, attempts, requestedAt, modelCalls, toolCalls, produced,
                    task, resolvesConflict);
        }
    }

    /** {@code contentStored} is false when the content was never recorded, omitted, or deleted after its retention. */
    public record ModelCall(UUID callId, Instant answeredAt, List<String> models, boolean contentStored) {

        public ModelCall {
            models = List.copyOf(models);
        }
    }

    public record ToolCall(
            int attempt,
            String tool,
            Instant admittedAt,
            String decision,
            String reason,
            String outcome,
            String argumentsSha256,
            String resultSha256) {}

    public record Artifact(UUID id, String type, int version, int attempt, String sha256, long size, Instant createdAt) {}
}
