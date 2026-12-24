package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Used by governance to answer where a change came from: the runs of a work item with their agent versions and
 * models, their model and tool calls and what they produced. It never holds content: not what was said, nor the
 * arguments and results of tools, only hashes and sizes.
 */
public interface RunHistory {

    /** Oldest run first; empty for a work item without runs. */
    List<RunRecord> of(WorkItemId workItemId);

    /**
     * {@code attempts} is how many attempts began, and {@code task} the task of a plan that the run worked on, or
     * null. With {@code resolvesConflict} it did not do that task but resolved the conflict of its changes.
     */
    record RunRecord(
            RunId runId,
            String stage,
            String agentRole,
            String agentVersion,
            String status,
            int attempts,
            Instant requestedAt,
            List<ModelCallRecord> modelCalls,
            List<ToolCallRecord> toolCalls,
            List<ArtifactRecord> artifacts,
            String task,
            boolean resolvesConflict) {

        public RunRecord(
                RunId runId,
                String stage,
                String agentRole,
                String agentVersion,
                String status,
                int attempts,
                Instant requestedAt,
                List<ModelCallRecord> modelCalls,
                List<ToolCallRecord> toolCalls,
                List<ArtifactRecord> artifacts) {
            this(runId, stage, agentRole, agentVersion, status, attempts, requestedAt, modelCalls, toolCalls, artifacts,
                    null, false);
        }
    }

    /** {@code contentStored} is false when the content was never recorded, omitted, or deleted after its retention. */
    record ModelCallRecord(UUID callId, Instant answeredAt, List<String> models, boolean contentStored) {}

    record ToolCallRecord(
            int attempt,
            String tool,
            Instant admittedAt,
            String decision,
            String reason,
            String outcome,
            String argumentsSha256,
            String resultSha256) {}

    record ArtifactRecord(UUID id, String type, int version, int attempt, String sha256, long size, Instant createdAt) {}
}
