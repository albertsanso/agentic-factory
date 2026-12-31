package dev.asf.agentexecution.core;

import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.List;

/**
 * One version of the specification of a work item, as the agent with the role {@code agentRole} wrote it in the run
 * {@code runId}. {@code number} counts the specifications of the work item from 1; it is not the version of their
 * type. {@code runId} and {@code stage} are null for the brief of a campaign. {@code coverage} is null while nobody tested work against this version.
 */
public record SpecificationDetails(
        int number,
        String stage,
        String agentRole,
        RunId runId,
        Instant createdAt,
        String sha256,
        Content content,
        CriteriaCoverage coverage) {

    public record Content(
            String summary,
            List<Criterion> criteria,
            List<String> assumptions,
            List<String> outOfScope,
            String designNotes) {

        public Content {
            criteria = List.copyOf(criteria);
            assumptions = List.copyOf(assumptions);
            outOfScope = List.copyOf(outOfScope);
        }
    }

    public record Criterion(String id, String text) {}
}
