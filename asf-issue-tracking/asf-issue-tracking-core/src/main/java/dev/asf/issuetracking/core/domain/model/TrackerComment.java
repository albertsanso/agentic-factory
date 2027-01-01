package dev.asf.issuetracking.core.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A comment that the factory made, or is about to make, in an issue. It is stored before it is posted, and its
 * {@link #marker} finds it again if the factory stopped in between. {@code key} tells comments of one kind apart: the
 * digest of a question, or the ID of a gate.
 */
public class TrackerComment {

    private static final Duration FIRST_DELAY = Duration.ofSeconds(15);
    private static final Duration LONGEST_DELAY = Duration.ofMinutes(5);

    private final UUID id;
    private final CommentKind kind;
    private final String key;
    /** The words that the factory did not write, so that they stay when the comment changes; null without any. */
    private final String quoted;
    private Long externalId;
    private String digest;
    private long ignoredUpTo;
    private boolean edited;
    private boolean answered;
    private int failures;
    private Instant nextAttempt;

    public TrackerComment(
            UUID id,
            CommentKind kind,
            String key,
            String quoted,
            Long externalId,
            String digest,
            long ignoredUpTo,
            boolean edited,
            boolean answered,
            int failures,
            Instant nextAttempt) {
        this.id = Objects.requireNonNull(id);
        this.kind = Objects.requireNonNull(kind);
        this.key = Objects.requireNonNull(key);
        this.quoted = quoted;
        this.externalId = externalId;
        this.digest = digest;
        this.ignoredUpTo = ignoredUpTo;
        this.edited = edited;
        this.answered = answered;
        this.failures = failures;
        this.nextAttempt = nextAttempt;
    }

    public static TrackerComment pending(CommentKind kind, String key, String quoted) {
        return new TrackerComment(
                UUID.randomUUID(), kind, key, quoted, null, null, 0, false, false, 0, null);
    }

    /** Hidden in the comment, and in no other one. */
    public String marker() {
        return "<!-- asf:comment:" + id + " -->";
    }

    public boolean isPosted() {
        return externalId != null;
    }

    public boolean isDue(Instant now) {
        return nextAttempt == null || !now.isBefore(nextAttempt);
    }

    void found(long comment) {
        externalId = comment;
        digest = null;
    }

    void sent(long comment, String sentDigest) {
        externalId = comment;
        digest = sentDigest;
        failures = 0;
        nextAttempt = null;
    }

    void failed(Instant now) {
        failures++;
        var delay = FIRST_DELAY.multipliedBy(1L << Math.min(failures - 1, 10));
        nextAttempt = now.plus(delay.compareTo(LONGEST_DELAY) > 0 ? LONGEST_DELAY : delay);
    }

    /** The requester wrote an answer that cannot be taken, as it was edited: a new comment is asked for. */
    void ignoreEdited(long upTo) {
        ignoredUpTo = Math.max(ignoredUpTo, upTo);
        edited = true;
    }

    void answered() {
        answered = true;
    }

    public UUID id() {
        return id;
    }

    public CommentKind kind() {
        return kind;
    }

    public String key() {
        return key;
    }

    public String quoted() {
        return quoted;
    }

    public Long externalId() {
        return externalId;
    }

    public String digest() {
        return digest;
    }

    public long ignoredUpTo() {
        return ignoredUpTo;
    }

    public boolean edited() {
        return edited;
    }

    public boolean isAnswered() {
        return answered;
    }

    public int failures() {
        return failures;
    }

    public Instant nextAttempt() {
        return nextAttempt;
    }
}
