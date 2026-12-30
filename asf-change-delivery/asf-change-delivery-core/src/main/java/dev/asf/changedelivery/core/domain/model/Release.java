package dev.asf.changedelivery.core.domain.model;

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
            String notes) {
        this.notes = notes;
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
                project, number, version, ReleaseState.DRAFT, 1, person, at, ranges, List.of(), true, null);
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
            String notes) {
        return new Release(
                project, number, version, state, revision, createdBy, createdAt, ranges, statements, reading, notes);
    }

    /**
     * Reads the draft again, each repository up to the commit that {@code commits} names for it, or the latest one.
     * False for a release that is no draft, or that waits to be read at these commits already.
     */
    public boolean readAgain(java.util.Map<String, String> commits) {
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

    private static List<String> requests(List<ReleaseRange> ranges) {
        return ranges.stream()
                .map(range -> range.repository() + " " + range.requested())
                .toList();
    }

    /** What people wrote about the release; blank is none. False for a release that is no draft, or for no change. */
    public boolean note(String text) {
        var next = text == null || text.isBlank() ? null : text;
        if (next != null && next.length() > MAX_NOTES) {
            throw new IllegalArgumentException("Notes have at most %d characters".formatted(MAX_NOTES));
        }
        if (state != ReleaseState.DRAFT || Objects.equals(next, notes)) {
            return false;
        }
        notes = next;
        return true;
    }

    public boolean state(Statement statement) {
        if (state != ReleaseState.DRAFT
                || statements.stream().anyMatch(known -> known.id().equals(statement.id()))) {
            return false;
        }
        statements.add(statement);
        return true;
    }

    public boolean withdrawStatement(UUID id) {
        return state == ReleaseState.DRAFT && statements.removeIf(statement -> statement.id().equals(id));
    }

    public boolean submit() {
        return move(state == ReleaseState.DRAFT && !reading, ReleaseState.IN_SIGN_OFF);
    }

    /** Refused by an approver, or taken back by those who prepare it. */
    public boolean backToDraft() {
        return move(state == ReleaseState.IN_SIGN_OFF, ReleaseState.DRAFT);
    }

    public boolean signed() {
        return move(state == ReleaseState.IN_SIGN_OFF, ReleaseState.SIGNED);
    }

    /** All tags exist. */
    public boolean released() {
        return move(state == ReleaseState.SIGNED, ReleaseState.RELEASED);
    }

    /** {@code tagged} says whether a tag of it exists already: then it cannot be cancelled. */
    public boolean cancel(boolean tagged) {
        return move(state.open() || state == ReleaseState.SIGNED && !tagged, ReleaseState.CANCELLED);
    }

    private boolean move(boolean applies, ReleaseState next) {
        if (applies) {
            state = next;
        }
        return applies;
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
