package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import java.time.Instant;
import java.util.List;

/**
 * {@code stage} is null until the first stage starts; {@code blockedReason} is set only when blocked.
 * {@code clarifications} are oldest first. {@code reworkRounds} counts the returns to an earlier stage since the
 * start, or since a person last retried, answered or asked for changes. {@code workflow} is the version that the work
 * item follows, {@code project} the key of the project that it stays in, {@code requester} who submitted its intent, and {@code delivering} whether it is, or was when it was
 * blocked, in delivery: a retry then delivers again and runs no agent. {@code requirement} is null for work that people
 * asked for by itself. {@code issue} is null unless an issue asked for the work, and {@code question} is the digest
 * of the question that an answer would answer now, or null. Both are null in what an earlier release stored.
 */
public record WorkItemView(
        WorkItemId id,
        String repository,
        String project,
        String description,
        WorkItemStatus status,
        String stage,
        String blockedReason,
        List<Clarification> clarifications,
        int reworkRounds,
        WorkflowRef workflow,
        String requester,
        boolean delivering,
        boolean inReview,
        Requirement requirement,
        Issue issue,
        String question) {

    /**
     * The issue of a tracker that asked for the work: the account of the tracker that set the label, and when.
     */
    public record Issue(String url, int number, String account, Instant labelledAt) {}

    /** One that no issue asked for, without an open question. */
    public WorkItemView(
            WorkItemId id,
            String repository,
            String project,
            String description,
            WorkItemStatus status,
            String stage,
            String blockedReason,
            List<Clarification> clarifications,
            int reworkRounds,
            WorkflowRef workflow,
            String requester,
            boolean delivering,
            boolean inReview,
            Requirement requirement) {
        this(id, repository, project, description, status, stage, blockedReason, clarifications, reworkRounds, workflow, requester, delivering, inReview, requirement, null, null);
    }

    /**
     * What a work item implements: the piece {@code slice} of a version of the requirement {@code number} of its
     * project, with the IDs of the criteria that it serves. {@code iteration} started it, or is null.
     */
    public record Requirement(int number, int version, String slice, List<String> criteria, Integer iteration) {

        public Requirement {
            criteria = List.copyOf(criteria);
        }
    }

    /** One that belongs to no requirement. */
    public WorkItemView(
            WorkItemId id,
            String repository,
            String project,
            String description,
            WorkItemStatus status,
            String stage,
            String blockedReason,
            List<Clarification> clarifications,
            int reworkRounds,
            WorkflowRef workflow,
            String requester,
            boolean delivering,
            boolean inReview) {
        this(id, repository, project, description, status, stage, blockedReason, clarifications, reworkRounds, workflow, requester, delivering, inReview, (Requirement) null);
    }

    public WorkItemView(
            WorkItemId id,
            String repository,
            String project,
            String description,
            WorkItemStatus status,
            String stage,
            String blockedReason,
            List<Clarification> clarifications,
            int reworkRounds,
            WorkflowRef workflow,
            String requester,
            boolean delivering) {
        this(id, repository, project, description, status, stage, blockedReason, clarifications, reworkRounds, workflow, requester, delivering, false);
    }

    /**
     * What a person answered when the work item was blocked for {@code question} in {@code stage}; or, for the
     * other kinds, what a reviewer asked to change at a gate or on the pull request, or what its checks reported,
     * with an empty question.
     */
    public record Clarification(String stage, String question, String answer, Kind kind) {

        public enum Kind {
            ANSWER,
            REQUESTED_CHANGE,
            REVIEW,
            CHECKS,
            CONFLICT
        }

        public Clarification(String stage, String question, String answer) {
            this(stage, question, answer, Kind.ANSWER);
        }
    }
}
