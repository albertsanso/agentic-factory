package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.List;

/**
 * One version of the specification of a work item, written by the agent with the role {@code agentRole} in the run
 * {@code runId}. {@code number} counts the specifications of the work item from 1. Whether its requester approved it
 * is up to governance. {@code runId} and {@code stage} are null, and {@code agentRole} empty, for the brief of a
 * campaign, which no agent wrote and which its start approved. {@code coverage} is null while nobody tested work against this version. All of it is what
 * agents wrote.
 */
public record Specification(
        int number,
        String stage,
        String agentRole,
        RunId runId,
        Instant createdAt,
        String sha256,
        String summary,
        List<Criterion> criteria,
        List<String> assumptions,
        List<String> outOfScope,
        String designNotes,
        Coverage coverage) {

    public Specification {
        criteria = List.copyOf(criteria);
        assumptions = List.copyOf(assumptions);
        outOfScope = List.copyOf(outOfScope);
    }

    public record Criterion(String id, String text) {}

    /** What the agent with the role {@code agentRole} says about every criterion, in their order. */
    public record Coverage(String agentRole, List<CriterionCoverage> criteria) {

        public Coverage {
            criteria = List.copyOf(criteria);
        }
    }

    /** {@code reason} says why no test covers the criterion {@code id}, and may be empty. */
    public record CriterionCoverage(String id, State state, List<String> tests, String reason) {

        public CriterionCoverage {
            tests = List.copyOf(tests);
        }
    }

    public enum State {
        COVERED,
        NOT_COVERED,
        /** The agent said nothing about it, or cannot. */
        NOT_REPORTED
    }
}
