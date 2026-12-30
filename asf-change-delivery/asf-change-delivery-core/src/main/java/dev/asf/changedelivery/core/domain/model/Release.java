package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.domain.event.ReleaseActionEvent;
import dev.asf.changedelivery.core.domain.event.ReleaseActionEvent.Action;
import dev.asf.changedelivery.core.domain.event.ReleaseRequestedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one release of a project, which holds a range of commits of each of its repositories. A transition
 * that does not apply returns false and records nothing, so that a repeat is harmless.
 *
 * <p>{@code reading} says that the ranges are still to be read. {@code revision} is that of the stored release: the
 * repository takes a change only of the one that it read.
 */
public class Release extends Entity {

    private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9.+-]{1,64}");

    private final String project;
    private final int number;
    private final String version;
    private ReleaseState state;
    private final int revision;
    private final String createdBy;
    private final Instant createdAt;
    private List<ReleaseRange> ranges;
    private final List<Statement> statements;
    private boolean reading;
    private String notes;
    private final List<ReleaseSubmission> submissions;

    /** The most characters that notes have. */
    public static final int MAX_NOTES = 100_000;

    private Release(
            String project,
            int number,
            String version,
            ReleaseState state,
            int revision,
            String createdBy,
            Instant createdAt,
            List<ReleaseRange> ranges,
            List<Statement> statements,
            boolean reading,
            String notes,
            List<ReleaseSubmission> submissions) {
        this.notes = notes;
        this.submissions = new ArrayList<>(submissions);
        this.project = Objects.requireNonNull(project, "project must not be null");
        this.number = number;
        this.version = Objects.requireNonNull(version, "version must not be null");
        this.state = Objects.requireNonNull(state, "state must not be null");
        this.revision = revision;
        this.createdBy = Objects.requireNonNull(createdBy, "createdBy must not be null");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.ranges = List.copyOf(ranges);
        this.statements = new ArrayList<>(statements);
        this.reading = reading;
    }

    /** A new draft, whose ranges are still to be read. */
    public static Release prepare(
            String project, int number, String version, List<ReleaseRange> ranges, String person, Instant at) {
        if (version == null || !VERSION.matcher(version).matches()) {
            throw new IllegalArgumentException(
                    "A version has letters, digits, '.', '-' and '+', and at most 64 of them");
        }
        if (ranges.isEmpty()) {
            throw new IllegalArgumentException("A release needs a repository");
        }
        var release = new Release(
                project, number, version, ReleaseState.DRAFT, 1, person, at, ranges, List.of(), true, null, List.of());
        release.record(Action.PREPARED, person);
        release.publishEvent(ReleaseRequestedEvent.of(project, number));
        return release;
    }

    /** A release loaded from storage: no events. */
    public static Release createExisting(
            String project,
            int number,
            String version,
            ReleaseState state,
            int revision,
            String createdBy,
            Instant createdAt,
            List<ReleaseRange> ranges,
            List<Statement> statements,
            boolean reading,
            String notes,
            List<ReleaseSubmission> submissions) {
        return new Release(project, number, version, state, revision, createdBy, createdAt, ranges, statements,
                reading, notes, submissions);
    }

    /**
     * Reads the draft again, each repository up to the commit that {@code commits} names for it, or the latest one.
     * False for a release that is no draft, or that waits to be read at these commits already.
     */
    public boolean readAgain(java.util.Map<String, String> commits, String person) {
        if (state != ReleaseState.DRAFT) {
            return false;
        }
        var next = ranges.stream()
                .map(range -> range.again(commits.get(range.repository())))
                .toList();
        if (reading && next.equals(ranges)) {
            return false;
        }
        ranges = next;
        reading = true;
        record(Action.CHANGED, person);
        publishEvent(ReleaseRequestedEvent.of(project, number));
        return true;
    }

    /**
     * What was read. False if nothing was to be read, or if it was read for other commits than are asked for now.
     */
    public boolean read(List<ReleaseRange> found) {
        if (state != ReleaseState.DRAFT || !reading || !requests(found).equals(requests(ranges))) {
            return false;
        }
        ranges = List.copyOf(found);
        reading = false;
        return true;
    }

    /** The same ranges with their builds as they are now. False for a release that is no draft, or for no change. */
    public boolean built(List<ReleaseRange> judged) {
        if (state != ReleaseState.DRAFT || reading || judged.equals(ranges)) {
            return false;
        }
        ranges = List.copyOf(judged);
        return true;
    }

    private static List<String> requests(List<ReleaseRange> ranges) {
        return ranges.stream()
                .map(range -> range.repository() + " " + range.requested())
                .toList();
    }

    /** What people wrote about the release; blank is none. False for a release that is no draft, or for no change. */
    public boolean note(String text, String person) {
        var next = text == null || text.isBlank() ? null : text;
        if (next != null && next.length() > MAX_NOTES) {
            throw new IllegalArgumentException("Notes have at most %d characters".formatted(MAX_NOTES));
        }
        if (state != ReleaseState.DRAFT || Objects.equals(next, notes)) {
            return false;
        }
        notes = next;
        record(Action.CHANGED, person);
        return true;
    }

    public boolean state(Statement statement) {
        if (state != ReleaseState.DRAFT
                || statements.stream().anyMatch(known -> known.id().equals(statement.id()))) {
            return false;
        }
        statements.add(statement);
        record(Action.STATEMENT_MADE, statement.author(), null, false, false, statement.covers());
        return true;
    }

    public boolean withdrawStatement(UUID id, String person) {
        var found = statements.stream().filter(statement -> statement.id().equals(id)).findFirst();
        if (state != ReleaseState.DRAFT || found.isEmpty()) {
            return false;
        }
        statements.remove(found.get());
        record(Action.STATEMENT_WITHDRAWN, person, null, false, false, found.get().covers());
        return true;
    }

    public boolean submit(ReleaseSubmission submission) {
        if (!move(state == ReleaseState.DRAFT && !reading, ReleaseState.IN_SIGN_OFF)) {
            return false;
        }
        submissions.add(submission);
        record(Action.SUBMITTED, submission.submittedBy());
        return true;
    }

    /**
     * One decision about what was submitted. A refusal returns the release to a draft, and the last missing approval
     * signs it. Whether the person has the role is for the caller to ask.
     */
    public void decide(SignOff decision) {
        if (state != ReleaseState.IN_SIGN_OFF) {
            throw ReleaseRefusedException.conflict("This release does not wait for its sign-off");
        }
        var submission = submission().orElseThrow();
        if (!submission.missingRoles().contains(decision.role())) {
            throw ReleaseRefusedException.conflict(
                    "Nobody has to decide as '%s' any more".formatted(decision.role()));
        }
        if (submission.decidedBy(decision.person())) {
            throw ReleaseRefusedException.conflict("You have decided already: each role needs another person");
        }
        if (statements.stream().anyMatch(statement -> statement.author().equals(decision.person()))) {
            throw ReleaseRefusedException.forbidden(
                    "You made a statement for this release, so somebody else has to decide about it");
        }
        if (decision.approved() && submission.needsSignature() && !decision.signed()) {
            throw ReleaseRefusedException.forbidden(
                    "This needs a signed approval: approve it in the portal, with your password");
        }
        // Nothing was asked to be signed, so nothing says that it was.
        var recorded = submission.needsSignature() && decision.approved()
                ? decision
                : new SignOff(decision.role(), decision.person(), decision.approved(), decision.comment(),
                        decision.decidedAt(), null);
        var next = submission.with(recorded);
        submissions.set(submissions.size() - 1, next);
        record(Action.DECIDED, recorded.person(), recorded.role(), recorded.approved(), recorded.signed(), List.of());
        if (!recorded.approved()) {
            state = ReleaseState.DRAFT;
        } else if (next.missingRoles().isEmpty()) {
            state = ReleaseState.SIGNED;
            record(Action.SIGNED, null);
        }
    }

    /** By those who prepare it, to change it. Earlier decisions no longer count. */
    public boolean takeBack(String person) {
        if (state != ReleaseState.IN_SIGN_OFF) {
            return false;
        }
        record(Action.TAKEN_BACK, person);
        state = ReleaseState.DRAFT;
        return true;
    }

    /** The ranges of a signed release that still need their tag. */
    public List<ReleaseRange> untagged() {
        return state != ReleaseState.SIGNED
                ? List.of()
                : ranges.stream()
                        .filter(range -> range.head() != null && !range.nothingNew() && range.tag() == null)
                        .toList();
    }

    /** Whether a tag of it exists, as far as was recorded. */
    public boolean tagged() {
        return ranges.stream().anyMatch(range -> range.tag() != null);
    }

    /** The tag of one repository exists. With the last of them the release is released. */
    public boolean tagged(String repository, String tag) {
        if (untagged().stream().noneMatch(range -> range.repository().equals(repository))) {
            return false;
        }
        ranges = ranges.stream()
                .map(range -> range.repository().equals(repository) ? range.tagged(tag) : range)
                .toList();
        record(Action.TAGGED, null, null, false, false, List.of(repository));
        if (untagged().isEmpty()) {
            state = ReleaseState.RELEASED;
        }
        return true;
    }

    /** Why one repository has no tag. False for no change. */
    public boolean tagFailed(String repository, String why) {
        var next = ranges.stream()
                .map(range -> range.repository().equals(repository) && range.tag() == null
                        ? range.tagFailed(why)
                        : range)
                .toList();
        if (state != ReleaseState.SIGNED || next.equals(ranges)) {
            return false;
        }
        ranges = next;
        return true;
    }

    /** {@code tagged} says whether a tag of it exists already: then it cannot be cancelled. */
    public boolean cancel(boolean tagged, String person) {
        if (!(state.open() || state == ReleaseState.SIGNED && !tagged)) {
            return false;
        }
        record(Action.CANCELLED, person);
        state = ReleaseState.CANCELLED;
        return true;
    }

    private boolean move(boolean applies, ReleaseState next) {
        if (applies) {
            state = next;
        }
        return applies;
    }

    private void record(Action action, String person) {
        record(action, person, null, false, false, List.of());
    }

    private void record(
            Action action, String person, String role, boolean approved, boolean signed, List<String> covers) {
        var digest = state == ReleaseState.DRAFT ? null : submission().map(ReleaseSubmission::digest).orElse(null);
        publishEvent(new ReleaseActionEvent(
                action, project, number, version, digest, person, role, approved, signed, covers));
    }

    /** What was submitted last, if anything was. It decides about the release only while that waits or is signed. */
    public java.util.Optional<ReleaseSubmission> submission() {
        return submissions.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(submissions.getLast());
    }

    /** Every submission, the oldest first, with its decisions. */
    public List<ReleaseSubmission> submissions() {
        return List.copyOf(submissions);
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String version() {
        return version;
    }

    public ReleaseState state() {
        return state;
    }

    public int revision() {
        return revision;
    }

    public String createdBy() {
        return createdBy;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public List<ReleaseRange> ranges() {
        return ranges;
    }

    public List<Statement> statements() {
        return List.copyOf(statements);
    }

    /** Null if nobody wrote any. */
    public String notes() {
        return notes;
    }

    public boolean reading() {
        return reading;
    }

    /** The work items of the ranges that were read. */
    public Set<dev.asf.platform.kernel.WorkItemId> workItems() {
        return ranges.stream()
                .filter(range -> range.contents() != null)
                .flatMap(range -> range.contents().work().stream())
                .map(ReleaseContents.Work::workItemId)
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new));
    }
}
