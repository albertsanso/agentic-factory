package dev.asf.quality.core.domain.model;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.event.StageVerifiedEvent;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the checking of the exit criteria of one stage. It is claimed with a lease, at most
 * {@link #MAX_ATTEMPTS} times, and ends with a result that is told once, or is withdrawn and tells nothing.
 */
public class Verification extends Entity {

    public static final int MAX_ATTEMPTS = 3;

    private final UUID id;
    private final WorkItemId workItemId;
    private final RunId runId;
    private final String stage;
    private final Criteria criteria;
    private final Instant requestedAt;
    private VerificationStatus status;
    private int attempts;
    private Instant leaseUntil;
    private Instant notBefore;
    private UUID artifactId;
    private String reason;
    private Instant finishedAt;

    private Verification(
            UUID id,
            WorkItemId workItemId,
            RunId runId,
            String stage,
            Criteria criteria,
            Instant requestedAt) {
        this.id = Objects.requireNonNull(id);
        this.workItemId = Objects.requireNonNull(workItemId);
        this.runId = Objects.requireNonNull(runId);
        this.stage = Objects.requireNonNull(stage);
        this.criteria = Objects.requireNonNull(criteria);
        this.requestedAt = Objects.requireNonNull(requestedAt);
    }

    public static Verification request(
            UUID id, WorkItemId workItemId, RunId runId, String stage, Criteria criteria, Instant now) {
        var verification = new Verification(id, workItemId, runId, stage, criteria, now);
        verification.status = VerificationStatus.PENDING;
        return verification;
    }

    /** A verification loaded from storage: no events. */
    public static Verification createExisting(
            UUID id,
            WorkItemId workItemId,
            RunId runId,
            String stage,
            Criteria criteria,
            Instant requestedAt,
            VerificationStatus status,
            int attempts,
            Instant leaseUntil,
            Instant notBefore,
            UUID artifactId,
            String reason,
            Instant finishedAt) {
        var verification = new Verification(id, workItemId, runId, stage, criteria, requestedAt);
        verification.status = status;
        verification.attempts = attempts;
        verification.leaseUntil = leaseUntil;
        verification.notBefore = notBefore;
        verification.artifactId = artifactId;
        verification.reason = reason;
        verification.finishedAt = finishedAt;
        return verification;
    }

    /** Whether it waits for someone to check it: queued and due, or claimed with a lease that expired. */
    public boolean claimable(Instant now) {
        return status == VerificationStatus.PENDING && (notBefore == null || !notBefore.isAfter(now))
                || status == VerificationStatus.RUNNING && leaseUntil.isBefore(now);
    }

    public boolean exhausted() {
        return attempts >= MAX_ATTEMPTS;
    }

    public void claim(Instant now, Instant until) {
        if (!claimable(now) || exhausted()) {
            throw new IllegalStateException("Verification " + id + " cannot be claimed");
        }
        status = VerificationStatus.RUNNING;
        attempts++;
        leaseUntil = until;
    }

    public boolean isHeldBy(int attempt) {
        return status == VerificationStatus.RUNNING && attempts == attempt;
    }

    public void renew(int attempt, Instant until) {
        if (isHeldBy(attempt)) {
            leaseUntil = until;
        }
    }

    /** Gives the claim back, to be tried again from {@code notBefore} on. */
    public void release(int attempt, Instant notBefore) {
        if (isHeldBy(attempt)) {
            status = VerificationStatus.PENDING;
            leaseUntil = null;
            this.notBefore = notBefore;
        }
    }

    /**
     * Records the result and tells it. {@code artifactId} names the check report and is null for a broken check;
     * {@code text} is what the work item is told.
     *
     * @return whether it applied: not if the claim of {@code attempt} has ended
     */
    public boolean finish(
            int attempt, VerificationStatus result, UUID artifactId, String text, Instant now) {
        if (!isHeldBy(attempt)) {
            return false;
        }
        end(result, artifactId, text, now);
        return true;
    }

    /** Ends as broken whatever holds it: no attempt is left. */
    public void abandon(String why, Instant now) {
        if (!status.ended()) {
            end(VerificationStatus.BROKEN, null, why, now);
        }
    }

    /** The work no longer needs the result. */
    public void withdraw() {
        if (!status.ended()) {
            status = VerificationStatus.WITHDRAWN;
            leaseUntil = null;
        }
    }

    private void end(VerificationStatus result, UUID artifactId, String text, Instant now) {
        if (result != VerificationStatus.PASSED && result != VerificationStatus.FAILED
                && result != VerificationStatus.BROKEN) {
            throw new IllegalArgumentException("Not a result: " + result);
        }
        status = result;
        leaseUntil = null;
        finishedAt = now;
        this.artifactId = artifactId;
        reason = result == VerificationStatus.BROKEN ? text : null;
        publishEvent(StageVerifiedEvent.of(id, workItemId, runId, stage, result, text));
    }

    public UUID id() {
        return id;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public String stage() {
        return stage;
    }

    public Criteria criteria() {
        return criteria;
    }

    public Instant requestedAt() {
        return requestedAt;
    }

    public VerificationStatus status() {
        return status;
    }

    public int attempts() {
        return attempts;
    }

    public Instant leaseUntil() {
        return leaseUntil;
    }

    public Instant notBefore() {
        return notBefore;
    }

    public UUID artifactId() {
        return artifactId;
    }

    /** Why it is broken, or null. */
    public String reason() {
        return reason;
    }

    public Instant finishedAt() {
        return finishedAt;
    }
}
