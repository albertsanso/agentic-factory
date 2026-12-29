package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.domain.event.ScopeDecidedEvent;
import dev.asf.workmanagement.core.domain.event.ScopeSubmittedEvent;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: a change of the scope of an active iteration, for one requirement. {@code from} is the version that
 * the iteration commits, or null for a requirement that it does not have, and {@code to} the one that it is to commit,
 * or null to take the requirement out. {@code cancels} says for each affected work item that is not done whether it is
 * cancelled; the others go on.
 */
public class ScopeChange extends Entity {

    public enum Status {
        SUBMITTED,
        APPLIED,
        REFUSED,
        /** Somebody submitted another change of the same requirement before this one was decided. */
        REPLACED
    }

    private final String project;
    private final int iteration;
    private final int id;
    private final int requirement;
    private final Integer from;
    private final Integer to;
    private final Map<WorkItemId, Boolean> cancels;
    private Submission submission;
    private Status status;

    private ScopeChange(
            String project,
            int iteration,
            int id,
            int requirement,
            Integer from,
            Integer to,
            Map<WorkItemId, Boolean> cancels,
            Submission submission,
            Status status) {
        this.project = project;
        this.iteration = iteration;
        this.id = id;
        this.requirement = requirement;
        this.from = from;
        this.to = to;
        this.cancels = Map.copyOf(cancels);
        this.submission = Objects.requireNonNull(submission, "submission must not be null");
        this.status = status;
    }

    /** Without {@code roles}, nobody has to approve it. */
    public static ScopeChange submit(
            String project,
            int iteration,
            int id,
            int requirement,
            Integer from,
            Integer to,
            Map<WorkItemId, Boolean> cancels,
            String digest,
            List<String> roles,
            String person,
            Instant now) {
        return submit(
                project, iteration, id, requirement, from, to, cancels, digest, roles, person, now, false);
    }

    public static ScopeChange submit(
            String project,
            int iteration,
            int id,
            int requirement,
            Integer from,
            Integer to,
            Map<WorkItemId, Boolean> cancels,
            String digest,
            List<String> roles,
            String person,
            Instant now,
            boolean needsSignature) {
        var change = new ScopeChange(
                project, iteration, id, requirement, from, to, cancels,
                new Submission(digest, roles, person, now, List.of(), needsSignature), Status.SUBMITTED);
        change.publishEvent(ScopeSubmittedEvent.of(project, iteration, id, digest, person));
        return change;
    }

    /** A change loaded from storage: no events. */
    public static ScopeChange createExisting(
            String project,
            int iteration,
            int id,
            int requirement,
            Integer from,
            Integer to,
            Map<WorkItemId, Boolean> cancels,
            Submission submission,
            Status status) {
        return new ScopeChange(project, iteration, id, requirement, from, to, cancels, submission, status);
    }

    /**
     * Records the decision of a person who has the role.
     *
     * @param read the digest of the change that the person saw
     * @param current that of the change with the work as it is now
     */
    public void decide(String read, String current, ScopeDecision decision) {
        requireOpen();
        if (!submission.digest().equals(read)) {
            throw PlanningRefusedException.conflict("This is not the change that you read. Look at it again", null);
        }
        // Whoever refuses it needs no current analysis.
        if (decision.approved() && !current.equals(read)) {
            throw PlanningRefusedException.conflict(
                    "Work that the change affects has moved on since it was submitted. Look at its effect again and submit "
                            + "it once more",
                    null);
        }
        Iteration.checkComment(decision);
        submission = submission.with(decision);
        if (!decision.approved()) {
            status = Status.REFUSED;
        }
        publishEvent(ScopeDecidedEvent.of(
                project, iteration, id, decision.approved(), decision.role(), read, decision.person()));
    }

    public boolean approved() {
        return status == Status.SUBMITTED && submission.approved();
    }

    /** What it says has been done, in the same transaction. */
    public void applied() {
        requireOpen();
        status = Status.APPLIED;
    }

    public void replaced() {
        requireOpen();
        status = Status.REPLACED;
    }

    public boolean open() {
        return status == Status.SUBMITTED;
    }

    private void requireOpen() {
        if (!open()) {
            throw PlanningRefusedException.conflict("The change does not wait for a decision any more", null);
        }
    }

    public String project() {
        return project;
    }

    public int iteration() {
        return iteration;
    }

    /** Counts the changes of its iteration from 1. */
    public int id() {
        return id;
    }

    public int requirement() {
        return requirement;
    }

    public Integer from() {
        return from;
    }

    public Integer to() {
        return to;
    }

    public Map<WorkItemId, Boolean> cancels() {
        return cancels;
    }

    public Submission submission() {
        return submission;
    }

    public Status status() {
        return status;
    }
}
