package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.domain.event.IterationClosedEvent;
import dev.asf.workmanagement.core.domain.event.IterationEndedEvent;
import dev.asf.workmanagement.core.domain.event.IterationPlannedEvent;
import dev.asf.workmanagement.core.domain.event.IterationStartedEvent;
import dev.asf.workmanagement.core.domain.event.ScopeDecidedEvent;
import dev.asf.workmanagement.core.domain.event.ScopeSubmittedEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: a timebox of a project with its goal, its capacity and the requirements that it commits. What the
 * scope means for work, capacity and approval is computed by {@code Scope}, which knows the requirements.
 *
 * <p>{@code revision} counts the changes of the plan, so that nobody overwrites what they have not seen.
 */
public class Iteration extends Entity {

    private static final int MAX_GOAL = 2_000;
    private static final int MAX_WEEKS = 12;
    private static final int MAX_COMMENT = 2_000;

    private final String project;
    private final int number;
    private String goal;
    private int weeks;
    private Capacity capacity;
    private IterationStatus status;
    private int revision;
    private final List<Commitment> commitments;
    /** The requirements that a person took out, each with their name: the factory does not put them back. */
    private final Map<Integer, String> removed;
    private Submission submission;
    private WorkflowRef workflow;
    private Instant startedAt;
    private Instant endsAt;
    private Instant endedAt;
    private Instant closedAt;
    private final List<CarriedWork> carriedWork;

    private Iteration(State state) {
        this.project = Objects.requireNonNull(state.project(), "project must not be null");
        this.number = state.number();
        this.goal = state.goal();
        this.weeks = state.weeks();
        this.capacity = Objects.requireNonNull(state.capacity(), "capacity must not be null");
        this.status = Objects.requireNonNull(state.status(), "status must not be null");
        this.revision = state.revision();
        this.commitments = new ArrayList<>(state.commitments());
        this.removed = new TreeMap<>(state.removed());
        this.submission = state.submission();
        this.workflow = state.workflow();
        this.startedAt = state.startedAt();
        this.endsAt = state.endsAt();
        this.endedAt = state.endedAt();
        this.closedAt = state.closedAt();
        this.carriedWork = new ArrayList<>(state.carriedWork());
    }

    /** Everything that is stored of an iteration, apart from its proposal, changes and report. */
    public record State(
            String project,
            int number,
            String goal,
            int weeks,
            Capacity capacity,
            IterationStatus status,
            int revision,
            List<Commitment> commitments,
            Map<Integer, String> removed,
            Submission submission,
            WorkflowRef workflow,
            Instant startedAt,
            Instant endsAt,
            Instant endedAt,
            Instant closedAt,
            List<CarriedWork> carriedWork) {}

    /** {@code actor} is null for the plan that carrying over opens. */
    public static Iteration createNew(
            String project, int number, String goal, int weeks, Capacity capacity, String actor) {
        var iteration = new Iteration(new State(
                project, number, "", 1, capacity, IterationStatus.PLANNED, 1, List.of(), Map.of(), null, null, null,
                null, null, null, List.of()));
        iteration.describe(goal, weeks, capacity);
        iteration.publishEvent(IterationPlannedEvent.of(project, number, actor));
        return iteration;
    }

    /** An iteration loaded from storage: no events. */
    public static Iteration createExisting(State state) {
        return new Iteration(state);
    }

    private void describe(String goal, int weeks, Capacity capacity) {
        var stripped = goal == null ? "" : goal.strip();
        if (stripped.length() > MAX_GOAL) {
            throw PlanningRefusedException.invalid(
                    "The goal has more than %d characters".formatted(MAX_GOAL), "goal");
        }
        if (weeks < 1 || weeks > MAX_WEEKS) {
            throw PlanningRefusedException.invalid("An iteration takes from 1 to %d weeks".formatted(MAX_WEEKS), "weeks");
        }
        this.goal = stripped;
        this.weeks = weeks;
        this.capacity = Objects.requireNonNull(capacity, "capacity must not be null");
    }

    /**
     * Replaces the plan by what a person wants. What they add or take out becomes a choice of theirs, which later
     * proposals keep. {@code chosen} has the version of each requirement, in the order in which they are shown.
     */
    public void plan(int read, String goal, int weeks, Capacity capacity, Map<Integer, Integer> chosen, String person) {
        requireRevision(read);
        requirePlannable();
        var before = plan();
        describe(goal, weeks, capacity);
        var kept = new LinkedHashMap<Integer, Commitment>();
        commitments.forEach(commitment -> kept.put(commitment.requirement(), commitment));
        var now = new ArrayList<Commitment>();
        chosen.forEach((requirement, version) -> {
            var known = kept.remove(requirement);
            now.add(known != null && known.version() == version
                    ? known
                    : new Commitment(requirement, version, person, known != null && known.carriedOver()));
            removed.remove(requirement);
        });
        kept.keySet().forEach(requirement -> removed.put(requirement, person));
        commitments.clear();
        commitments.addAll(now);
        if (!plan().equals(before)) {
            changed();
        }
    }

    /** Takes over a scope that keeps every choice of people. Another one makes approvals void. */
    public void propose(List<Commitment> proposed) {
        requirePlannable();
        if (!commitments.equals(proposed)) {
            commitments.clear();
            commitments.addAll(proposed);
        }
        // Also if it is the same: its requirements may be split now.
        changed();
    }

    private List<Object> plan() {
        return List.of(goal, weeks, capacity, List.copyOf(commitments), Map.copyOf(removed));
    }

    /** Puts what the iteration before did not finish first. */
    public void carryOver(List<Commitment> unfinished, List<CarriedWork> work) {
        requirePlannable();
        var numbers = unfinished.stream().map(Commitment::requirement).toList();
        // Whoever has planned another version of one already meant that.
        var first = unfinished.stream()
                .map(commitment -> commitment(commitment.requirement())
                        .map(planned -> new Commitment(
                                planned.requirement(), planned.version(), planned.chosenBy(), true))
                        .orElse(commitment))
                .toList();
        commitments.removeIf(commitment -> numbers.contains(commitment.requirement()));
        commitments.addAll(0, first);
        numbers.forEach(removed::remove);
        carriedWork.addAll(work);
        changed();
    }

    /** Something that the scope relies on changed, such as the split of a requirement: approvals no longer count. */
    public void touched() {
        if (status == IterationStatus.SUBMITTED || status == IterationStatus.PLANNED) {
            changed();
        }
    }

    private void changed() {
        revision++;
        submission = null;
        status = IterationStatus.PLANNED;
    }

    /** Asks for approval of the scope with this {@code digest}, for each of {@code roles} by another person. */
    public void submit(int read, String digest, List<String> roles, String person, Instant now) {
        submit(read, digest, roles, person, now, false);
    }

    /** With {@code needsSignature}, which the workflow of the iteration says, approvals must be signed. */
    public void submit(
            int read, String digest, List<String> roles, String person, Instant now, boolean needsSignature) {
        requireRevision(read);
        requirePlannable();
        if (status == IterationStatus.SUBMITTED && submission.digest().equals(digest)) {
            return;
        }
        submission = new Submission(digest, roles, person, now, List.of(), needsSignature);
        status = IterationStatus.SUBMITTED;
        revision++;
        publishEvent(ScopeSubmittedEvent.of(project, number, null, digest, person));
    }

    /**
     * Records the decision of a person who has the role. A refusal ends the submission, and the plan can change.
     *
     * @param read the digest of the scope that the person saw
     * @param current that of the scope as it is now
     */
    public void decide(String read, String current, ScopeDecision decision) {
        if (status != IterationStatus.SUBMITTED) {
            throw PlanningRefusedException.conflict("The scope does not wait for a decision", null);
        }
        if (!submission.digest().equals(read) || !current.equals(read)) {
            throw PlanningRefusedException.conflict("The scope has changed since you read it. Look at it again", null);
        }
        checkComment(decision);
        submission = submission.with(decision);
        if (!decision.approved()) {
            status = IterationStatus.PLANNED;
        }
        revision++;
        publishEvent(ScopeDecidedEvent.of(
                project, number, null, decision.approved(), decision.role(), read, decision.person()));
    }

    static void checkComment(ScopeDecision decision) {
        var comment = decision.comment();
        if (!decision.approved() && (comment == null || comment.isBlank())) {
            throw PlanningRefusedException.invalid("Say what should change", "comment");
        }
        if (comment != null && comment.length() > MAX_COMMENT) {
            throw PlanningRefusedException.invalid(
                    "The comment has more than %d characters".formatted(MAX_COMMENT), "comment");
        }
    }

    /**
     * Starts the time of the iteration. {@code digest} and {@code roles} are those of the scope as it is now, so that
     * nothing starts that nobody has approved.
     */
    public void start(String digest, List<String> roles, WorkflowRef workflow, String person, Instant now) {
        requirePlannable();
        var approved = status == IterationStatus.SUBMITTED
                && submission.digest().equals(digest)
                && submission.approved()
                && submission.requiredRoles().containsAll(roles);
        if (!roles.isEmpty() && !approved) {
            throw PlanningRefusedException.conflict(
                    "The scope is not approved yet: it needs %s".formatted(String.join(", ", missing(digest, roles))),
                    null);
        }
        this.workflow = Objects.requireNonNull(workflow, "workflow must not be null");
        status = IterationStatus.ACTIVE;
        startedAt = now;
        endsAt = now.plus(Duration.ofDays(7L * weeks));
        revision++;
        publishEvent(IterationStartedEvent.of(
                project, number, commitments.stream().map(Commitment::requirement).toList(), endsAt, person));
    }

    private List<String> missing(String digest, List<String> roles) {
        return status == IterationStatus.SUBMITTED && submission.digest().equals(digest)
                ? roles.stream()
                        .filter(role -> submission.missingRoles().contains(role)
                                || !submission.requiredRoles().contains(role))
                        .toList()
                : roles;
    }

    /** {@code person} is null if its time is over. Repeating it changes nothing. */
    public void end(String person, Instant now) {
        if (status == IterationStatus.IN_REVIEW) {
            return;
        }
        if (status != IterationStatus.ACTIVE) {
            throw PlanningRefusedException.conflict("Only an active iteration can end", null);
        }
        status = IterationStatus.IN_REVIEW;
        endedAt = now;
        revision++;
        publishEvent(IterationEndedEvent.of(project, number, person));
    }

    /**
     * Replaces the committed version of a requirement while the iteration is active, adds one, or with {@code version}
     * null takes it out.
     */
    public void changeScope(int requirement, Integer version, String person) {
        requireActive();
        var known = commitment(requirement);
        if (version == null) {
            commitments.removeIf(commitment -> commitment.requirement() == requirement);
        } else if (known.isPresent()) {
            commitments.replaceAll(commitment -> commitment.requirement() == requirement
                    ? new Commitment(requirement, version, person, commitment.carriedOver())
                    : commitment);
        } else {
            commitments.add(new Commitment(requirement, version, person, false));
        }
        revision++;
    }

    public void requireActive() {
        if (status != IterationStatus.ACTIVE) {
            throw PlanningRefusedException.conflict("Only the scope of an active iteration is changed this way", null);
        }
    }

    /** Ends the review. {@code carriedOver} and {@code returned} are the unfinished requirements. */
    public void close(List<Integer> carriedOver, List<Integer> returned, String person, Instant now) {
        requireInReview();
        status = IterationStatus.CLOSED;
        closedAt = now;
        revision++;
        publishEvent(IterationClosedEvent.of(project, number, carriedOver, returned, person));
    }

    public void requireInReview() {
        if (status != IterationStatus.IN_REVIEW) {
            throw PlanningRefusedException.conflict(
                    status == IterationStatus.CLOSED
                            ? "The iteration is closed already"
                            : "Only an iteration in review can be closed: end it first",
                    null);
        }
    }

    public boolean plannable() {
        return status == IterationStatus.PLANNED || status == IterationStatus.SUBMITTED;
    }

    public boolean running() {
        return status == IterationStatus.ACTIVE || status == IterationStatus.IN_REVIEW;
    }

    private void requirePlannable() {
        if (!plannable()) {
            throw PlanningRefusedException.conflict("The iteration has started, so its plan cannot change", null);
        }
    }

    /** Refuses whoever has read an older revision. */
    public void requireRead(int read) {
        requireRevision(read);
    }

    private void requireRevision(int read) {
        if (read != revision) {
            throw PlanningRefusedException.conflict(
                    "Somebody else changed the iteration in the meantime. Read it again", null);
        }
    }

    public Optional<Commitment> commitment(int requirement) {
        return commitments.stream().filter(one -> one.requirement() == requirement).findFirst();
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String goal() {
        return goal;
    }

    public int weeks() {
        return weeks;
    }

    public Capacity capacity() {
        return capacity;
    }

    public IterationStatus status() {
        return status;
    }

    public int revision() {
        return revision;
    }

    /** What is carried over comes first. */
    public List<Commitment> commitments() {
        return List.copyOf(commitments);
    }

    /** By number, with who took each out. */
    public Map<Integer, String> removed() {
        return Map.copyOf(removed);
    }

    /** The last one; null if nobody has submitted the scope since it changed. After a refusal it is still there. */
    public Submission submission() {
        return submission;
    }

    /** The version that its work follows from start to end; null before it starts. */
    public WorkflowRef workflow() {
        return workflow;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public Instant endsAt() {
        return endsAt;
    }

    public Instant endedAt() {
        return endedAt;
    }

    public Instant closedAt() {
        return closedAt;
    }

    public List<CarriedWork> carriedWork() {
        return List.copyOf(carriedWork);
    }

    public State state() {
        return new State(
                project, number, goal, weeks, capacity, status, revision, commitments(), removed(), submission,
                workflow, startedAt, endsAt, endedAt, closedAt, carriedWork());
    }
}
