package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.AttemptEndedEvent;
import dev.asf.agentexecution.core.domain.event.DefectsFoundEvent;
import dev.asf.agentexecution.core.domain.event.RunCompletedEvent;
import dev.asf.agentexecution.core.domain.event.RunFailedEvent;
import dev.asf.agentexecution.core.domain.event.RunStartedEvent;
import dev.asf.agentexecution.core.domain.event.TranscriptReadEvent;
import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one task for an agent, from the queue to its result. A worker holds the run by a claim,
 * which {@code attempt} identifies and which lasts as long as its lease is renewed. What an ended or
 * replaced claim asks for has no effect.
 */
public class Run extends Entity {

    private final RunId id;
    private final RunTask task;
    private final AgentVersionNumber agentVersion;
    private RunStatus status;
    private int attempt;
    private Instant leaseUntil;
    private String tokenHash;
    private boolean workspaceOpened;
    private RunOutcome result;
    private RunChanges changes;
    private final Instant queuedAt;
    private Instant claimedAt;

    private Run(
            RunId id,
            RunTask task,
            AgentVersionNumber agentVersion,
            RunStatus status,
            int attempt,
            Instant leaseUntil,
            String tokenHash,
            boolean workspaceOpened,
            RunOutcome result,
            RunChanges changes,
            Instant queuedAt,
            Instant claimedAt) {
        this.queuedAt = queuedAt;
        this.claimedAt = claimedAt;
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.task = Objects.requireNonNull(task, "task must not be null");
        this.agentVersion = Objects.requireNonNull(agentVersion, "agentVersion must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        if (status == RunStatus.RUNNING) {
            Objects.requireNonNull(leaseUntil, "a running run needs a lease");
        }
        this.attempt = attempt;
        this.leaseUntil = leaseUntil;
        this.tokenHash = tokenHash;
        this.workspaceOpened = workspaceOpened;
        this.result = result;
        this.changes = changes;
    }

    /** A run that waits for a worker. It announces itself only when one claims it. */
    public static Run createNew(RunId id, RunTask task, AgentVersionNumber agentVersion) {
        return new Run(id, task, agentVersion, RunStatus.QUEUED, 0, null, null, false, null, null, null, null);
    }

    /** A run loaded from storage whose times are not needed or not known. */
    public static Run createExisting(
            RunId id,
            RunTask task,
            AgentVersionNumber agentVersion,
            RunStatus status,
            int attempt,
            Instant leaseUntil,
            String tokenHash,
            boolean workspaceOpened,
            RunOutcome result,
            RunChanges changes) {
        return createExisting(
                id, task, agentVersion, status, attempt, leaseUntil, tokenHash, workspaceOpened, result, changes, null,
                null);
    }

    /** A run loaded from storage: no events. */
    public static Run createExisting(
            RunId id,
            RunTask task,
            AgentVersionNumber agentVersion,
            RunStatus status,
            int attempt,
            Instant leaseUntil,
            String tokenHash,
            boolean workspaceOpened,
            RunOutcome result,
            RunChanges changes,
            Instant queuedAt,
            Instant claimedAt) {
        return new Run(
                id, task, agentVersion, status, attempt, leaseUntil, tokenHash, workspaceOpened, result, changes,
                queuedAt, claimedAt);
    }

    /** Starts the next attempt. The token and workspace of the previous one no longer count. */
    public void claim(Instant now, Instant leaseUntil, int maxAttempts, String tokenHash) {
        if (status != RunStatus.QUEUED && !(leaseExpired(now) && attempt < maxAttempts)) {
            throw new IllegalStateException("Run " + id + " cannot be claimed");
        }
        if (attempt > 0) {
            publishEvent(AttemptEndedEvent.of(id, attempt));
        }
        status = RunStatus.RUNNING;
        attempt++;
        claimedAt = now;
        this.leaseUntil = Objects.requireNonNull(leaseUntil, "leaseUntil must not be null");
        this.tokenHash = Objects.requireNonNull(tokenHash, "tokenHash must not be null");
        workspaceOpened = false;
        publishEvent(RunStartedEvent.of(
                id, task.workItemId(), task.stage(), attempt, task.agentRole(), agentVersion.toString()));
    }

    /** Fails a run whose workers all disappeared. */
    public void giveUp(Instant now, int maxAttempts) {
        if (!leaseExpired(now) || attempt < maxAttempts) {
            throw new IllegalStateException("Run " + id + " still has a chance to finish");
        }
        end(
                new RunOutcome.Failed(
                        "The agent worker stopped responding on all %d attempts".formatted(maxAttempts)),
                null);
    }

    /** Somebody read the transcript of this run. It changes nothing about the run, and is recorded. */
    public boolean transcriptRead(String actor) {
        publishEvent(TranscriptReadEvent.of(id, task.workItemId(), actor));
        return true;
    }

    /** Returns false if the claim has ended. */
    public boolean renew(int attempt, Instant leaseUntil) {
        if (!isHeldBy(attempt)) {
            return false;
        }
        this.leaseUntil = Objects.requireNonNull(leaseUntil, "leaseUntil must not be null");
        return true;
    }

    /** Returns false if the claim has ended. */
    public boolean openWorkspace(int attempt) {
        if (!isHeldBy(attempt)) {
            return false;
        }
        workspaceOpened = true;
        return true;
    }

    /** {@code changes} may be null. Returns false if the claim has ended. */
    public boolean finish(int attempt, RunOutcome result, RunChanges changes) {
        if (!isHeldBy(attempt)) {
            return false;
        }
        end(Objects.requireNonNull(result, "result must not be null"), changes);
        return true;
    }

    /**
     * Withdraws a queued run and stops a running one, without an event: nobody waits for the outcome. Returns
     * false if the run has ended.
     */
    public boolean cancel() {
        if (status != RunStatus.QUEUED && status != RunStatus.RUNNING) {
            return false;
        }
        if (status == RunStatus.RUNNING) {
            publishEvent(AttemptEndedEvent.of(id, attempt));
        }
        status = RunStatus.CANCELLED;
        leaseUntil = null;
        return true;
    }

    /** Whether this claim is the current one. It stays so after its lease expired, until another replaces it. */
    public boolean isHeldBy(int attempt) {
        return status == RunStatus.RUNNING && this.attempt == attempt;
    }

    /** Whether the token of the current claim gives access. */
    public boolean isActive(Instant now) {
        return status == RunStatus.RUNNING && !leaseUntil.isBefore(now);
    }

    private boolean leaseExpired(Instant now) {
        return status == RunStatus.RUNNING && leaseUntil.isBefore(now);
    }

    private void end(RunOutcome result, RunChanges changes) {
        this.result = result;
        this.changes = changes;
        leaseUntil = null;
        publishEvent(AttemptEndedEvent.of(id, attempt));
        switch (result) {
            case RunOutcome.Succeeded _ -> {
                status = RunStatus.SUCCEEDED;
                publishEvent(RunCompletedEvent.of(
                        id, task.workItemId(), task.stage(), task.agentRole(), attempt));
            }
            case RunOutcome.DefectsFound(_, var findings, _, _) -> {
                status = RunStatus.DEFECTS_FOUND;
                publishEvent(DefectsFoundEvent.of(
                        id, task.workItemId(), task.stage(), findings, task.agentRole(), attempt));
            }
            case RunOutcome.Failed(var reason) -> {
                status = RunStatus.FAILED;
                publishEvent(RunFailedEvent.of(
                        id, task.workItemId(), task.stage(), reason, task.agentRole(), attempt));
            }
        }
    }

    public RunId id() {
        return id;
    }

    public RunTask task() {
        return task;
    }

    /** The version of the agent that does the work, in every attempt. */
    public AgentVersionNumber agentVersion() {
        return agentVersion;
    }

    public RunStatus status() {
        return status;
    }

    /** The number of claims so far; the latest one identifies the current claim. */
    public int attempt() {
        return attempt;
    }

    /** Null unless the run is running. */
    public Instant leaseUntil() {
        return leaseUntil;
    }

    /** Null until the first claim. */
    public String tokenHash() {
        return tokenHash;
    }

    public boolean workspaceOpened() {
        return workspaceOpened;
    }

    /** When it was queued. Set by storage, so null for a run that was not loaded from it. */
    public Instant queuedAt() {
        return queuedAt;
    }

    /** When the current claim was made; null before the first one. */
    public Instant claimedAt() {
        return claimedAt;
    }

    /** Null until the run ends, and if it was cancelled. */
    public RunOutcome result() {
        return result;
    }

    /** Null unless the run succeeded or found defects, and used a sandbox. */
    public RunChanges changes() {
        return changes;
    }
}
