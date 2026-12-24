package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: a request to an agent to propose the scope of a planned iteration. Its ID takes the place of a work
 * item in the run. {@code revision} is that of the plan when it was asked for; it is applied to the plan as it is when
 * the agent has finished.
 */
public class Proposal extends Entity {

    public enum Status {
        RUNNING,
        APPLIED,
        /** The agent failed or what it wrote is not valid; the plan is as it was. */
        FAILED,
        /** The plan was submitted or started meanwhile. */
        DISCARDED
    }

    private final WorkItemId id;
    private final String project;
    private final int iteration;
    private final String requestedBy;
    private final Instant requestedAt;
    private final int revision;
    private final List<ProposalCandidate> candidates;
    private final List<Integer> leftOut;
    private Status status;
    private String reason;
    private List<Judgment> judgments;
    private List<Deferral> deferrals;

    private Proposal(
            WorkItemId id,
            String project,
            int iteration,
            String requestedBy,
            Instant requestedAt,
            int revision,
            List<ProposalCandidate> candidates,
            List<Integer> leftOut,
            Status status,
            String reason,
            List<Judgment> judgments,
            List<Deferral> deferrals) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.project = project;
        this.iteration = iteration;
        this.requestedBy = requestedBy;
        this.requestedAt = requestedAt;
        this.revision = revision;
        this.candidates = List.copyOf(candidates);
        this.leftOut = List.copyOf(leftOut);
        this.status = status;
        this.reason = reason;
        this.judgments = List.copyOf(judgments);
        this.deferrals = List.copyOf(deferrals);
    }

    /** {@code leftOut} are the requirements that were too many to be judged. */
    public static Proposal request(
            WorkItemId id,
            Iteration iteration,
            List<ProposalCandidate> candidates,
            List<Integer> leftOut,
            String person,
            Instant now) {
        return new Proposal(
                id, iteration.project(), iteration.number(), person, now, iteration.revision(), candidates, leftOut,
                Status.RUNNING, null, List.of(), List.of());
    }

    public static Proposal createExisting(
            WorkItemId id,
            String project,
            int iteration,
            String requestedBy,
            Instant requestedAt,
            int revision,
            List<ProposalCandidate> candidates,
            List<Integer> leftOut,
            Status status,
            String reason,
            List<Judgment> judgments,
            List<Deferral> deferrals) {
        return new Proposal(
                id, project, iteration, requestedBy, requestedAt, revision, candidates, leftOut, status, reason,
                judgments, deferrals);
    }

    /** Ends only once: a repeat changes nothing, and returns false. */
    public boolean apply(List<Judgment> judgments, List<Deferral> deferrals) {
        if (!running()) {
            return false;
        }
        status = Status.APPLIED;
        this.judgments = List.copyOf(judgments);
        this.deferrals = List.copyOf(deferrals);
        return true;
    }

    public void fail(String why) {
        end(Status.FAILED, why);
    }

    public void discard(String why) {
        end(Status.DISCARDED, why);
    }

    private void end(Status ended, String why) {
        if (running()) {
            status = ended;
            reason = why;
        }
    }

    public boolean running() {
        return status == Status.RUNNING;
    }

    public WorkItemId id() {
        return id;
    }

    public String project() {
        return project;
    }

    public int iteration() {
        return iteration;
    }

    public String requestedBy() {
        return requestedBy;
    }

    public Instant requestedAt() {
        return requestedAt;
    }

    public int revision() {
        return revision;
    }

    public List<ProposalCandidate> candidates() {
        return candidates;
    }

    public List<Integer> leftOut() {
        return leftOut;
    }

    public Status status() {
        return status;
    }

    /** Why it failed or was discarded, or null. */
    public String reason() {
        return reason;
    }

    public List<Judgment> judgments() {
        return judgments;
    }

    public List<Deferral> deferrals() {
        return deferrals;
    }
}
