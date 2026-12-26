package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.AttemptEndedEvent;
import dev.asf.agentexecution.core.domain.event.DefectsFoundEvent;
import dev.asf.agentexecution.core.domain.event.ProposalEndedEvent;
import dev.asf.agentexecution.core.domain.event.ReplayEndedEvent;
import dev.asf.agentexecution.core.domain.event.ReplayRequestedEvent;
import dev.asf.agentexecution.core.domain.event.ReplayStoppedEvent;
import dev.asf.agentexecution.core.domain.event.RunCompletedEvent;
import dev.asf.agentexecution.core.domain.event.RunFailedEvent;
import dev.asf.agentexecution.core.domain.event.RunStartedEvent;
import dev.asf.agentexecution.core.domain.event.TranscriptReadEvent;
import dev.asf.agentexecution.core.domain.event.TrialEndedEvent;
import dev.asf.platform.kernel.RunId;
import java.time.Duration;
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
    private final Instant queuedAt;
    private Instant claimedAt;
    private RunPurpose purpose = RunPurpose.WORK;
    private Instant endedAt;
    private RunId replayOf;
    private String requestedBy;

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
    }

    /** A run that waits for a worker. It announces itself only when one claims it. */
    public static Run createNew(RunId id, RunTask task, AgentVersionNumber agentVersion) {
        return new Run(id, task, agentVersion, RunStatus.QUEUED, 0, null, null, false, null, null, null);
    }

    /**
     * A run of an agent evaluation, without a work item: its task names a trial in place of one. It ends with
     * {@code TrialEnded} in place of the events of a run.
     */
    public static Run createTrial(RunId id, RunTask task, AgentVersionNumber agentVersion) {
        var run = createNew(id, task, agentVersion);
        run.purpose = RunPurpose.TRIAL;
        return run;
    }

    /**
     * A run that proposes the scope of an iteration: its task names the proposal in place of a work item. It ends with
     * {@code ProposalEnded} in place of the events of a run.
     */
    public static Run createProposal(RunId id, RunTask task, AgentVersionNumber agentVersion) {
        var run = createNew(id, task, agentVersion);
        run.purpose = RunPurpose.PROPOSAL;
        return run;
    }

    /**
     * A repetition of the run {@code replayOf} that {@code requestedBy} asked for: its task names the replay in place of
     * a work item and is pinned to where the repeated run started. It ends with {@code ReplayEnded} in place of the
     * events of a run.
     */
    public static Run createReplay(
            RunId id, RunTask task, AgentVersionNumber agentVersion, RunId replayOf, String requestedBy) {
        Objects.requireNonNull(task.start(), "a replay needs a pinned start");
        var run = createNew(id, task, agentVersion);
        run.purpose = RunPurpose.REPLAY;
        run.replayOf = Objects.requireNonNull(replayOf, "replayOf must not be null");
        run.requestedBy = Objects.requireNonNull(requestedBy, "requestedBy must not be null");
        run.publishEvent(ReplayRequestedEvent.of(id, replayOf, requestedBy));
        return run;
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
            RunOutcome result) {
        return createExisting(
                id, task, agentVersion, status, attempt, leaseUntil, tokenHash, workspaceOpened, result, null, null);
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
            Instant queuedAt,
            Instant claimedAt) {
        return new Run(
                id, task, agentVersion, status, attempt, leaseUntil, tokenHash, workspaceOpened, result,
                queuedAt, claimedAt);
    }

    /** As {@link #createExisting}, for a purpose, and with the end of a run that ended. */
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
            Instant queuedAt,
            Instant claimedAt,
            RunPurpose purpose,
            Instant endedAt) {
        var run = createExisting(
                id, task, agentVersion, status, attempt, leaseUntil, tokenHash, workspaceOpened, result,
                queuedAt, claimedAt);
        run.purpose = purpose;
        run.endedAt = endedAt;
        return run;
    }

    /** As the full {@code createExisting}, for a replay. */
    public static Run createExistingReplay(Run loaded, RunId replayOf, String requestedBy) {
        loaded.replayOf = replayOf;
        loaded.requestedBy = requestedBy;
        return loaded;
    }

    /** Starts the next attempt. The token and workspace of the previous one no longer count. */
    public void claim(Instant now, Instant leaseUntil, int maxAttempts, String tokenHash) {
        if (status != RunStatus.QUEUED && !(leaseExpired(now) && attempt < maxAttempts)) {
            throw new IllegalStateException("Run " + id + " cannot be claimed");
        }
        if (attempt > 0) {
            publishEvent(AttemptEndedEvent.of(id, attempt, lostAt(now)));
        }
        status = RunStatus.RUNNING;
        attempt++;
        claimedAt = now;
        this.leaseUntil = Objects.requireNonNull(leaseUntil, "leaseUntil must not be null");
        this.tokenHash = Objects.requireNonNull(tokenHash, "tokenHash must not be null");
        workspaceOpened = false;
        publishEvent(RunStartedEvent.of(
                id, task.workItemId(), task.stage(), attempt, task.agentRole(), agentVersion.toString(),
                task.planTask()));
    }

    /** Fails a run whose workers all disappeared. */
    public void giveUp(Instant now, int maxAttempts) {
        if (!leaseExpired(now) || attempt < maxAttempts) {
            throw new IllegalStateException("Run " + id + " still has a chance to finish");
        }
        end(new RunOutcome.Failed(
                "The agent worker stopped responding on all %d attempts".formatted(maxAttempts),
                FailureCause.FACTORY), now, lostAt(now));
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

    /** Returns false if the claim has ended. */
    public boolean finish(int attempt, RunOutcome result, Instant now) {
        if (!isHeldBy(attempt)) {
            return false;
        }
        end(Objects.requireNonNull(result, "result must not be null"), now, now);
        return true;
    }

    /**
     * Withdraws a queued run and stops a running one, without an event: nobody waits for the outcome. Returns
     * false if the run has ended.
     */
    public boolean cancel(Instant now) {
        if (status != RunStatus.QUEUED && status != RunStatus.RUNNING) {
            return false;
        }
        if (status == RunStatus.RUNNING) {
            publishEvent(AttemptEndedEvent.of(id, attempt, now));
        }
        status = RunStatus.CANCELLED;
        endedAt = Objects.requireNonNull(now, "now must not be null");
        leaseUntil = null;
        return true;
    }

    /** Cancels a replay that a person no longer wants. Returns false if it has ended. */
    public boolean stop(String actor, Instant now) {
        if (purpose != RunPurpose.REPLAY || !cancel(now)) {
            return false;
        }
        publishEvent(ReplayStoppedEvent.of(id, replayOf, actor));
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

    /** A claim that nobody renewed stopped working when its lease ran out, however late that is noticed. */
    private Instant lostAt(Instant now) {
        return leaseUntil != null && leaseUntil.isBefore(now) ? leaseUntil : now;
    }

    private void end(RunOutcome result, Instant now, Instant attemptEnded) {
        endedAt = Objects.requireNonNull(now, "now must not be null");
        this.result = result;
        leaseUntil = null;
        publishEvent(AttemptEndedEvent.of(id, attempt, attemptEnded));
        status = switch (result) {
            case RunOutcome.Succeeded _ -> RunStatus.SUCCEEDED;
            case RunOutcome.DefectsFound _ -> RunStatus.DEFECTS_FOUND;
            case RunOutcome.Failed _ -> RunStatus.FAILED;
        };
        if (purpose == RunPurpose.PROPOSAL) {
            publishEvent(ProposalEndedEvent.of(
                    id,
                    task.workItemId(),
                    status.name(),
                    result instanceof RunOutcome.Failed failed ? failed.reason() : null,
                    attempt));
            return;
        }
        if (purpose == RunPurpose.REPLAY) {
            publishEvent(ReplayEndedEvent.of(id, replayOf, status.name(), attempt));
            return;
        }
        if (purpose == RunPurpose.TRIAL) {
            publishEvent(TrialEndedEvent.of(
                    id,
                    task.workItemId(),
                    status.name(),
                    result instanceof RunOutcome.Failed failed ? failed.cause() : null,
                    attempt,
                    claimedAt == null ? Duration.ZERO : Duration.between(claimedAt, Instant.now())));
            return;
        }
        switch (result) {
            case RunOutcome.Succeeded _ -> publishEvent(RunCompletedEvent.of(
                    id, task.workItemId(), task.stage(), task.agentRole(), attempt, task.planTask()));
            case RunOutcome.DefectsFound(_, var findings, _, _) -> publishEvent(DefectsFoundEvent.of(
                    id, task.workItemId(), task.stage(), findings, task.agentRole(), attempt, task.planTask()));
            case RunOutcome.Failed(var reason, _, _) -> publishEvent(RunFailedEvent.of(
                    id, task.workItemId(), task.stage(), reason, task.agentRole(), attempt, task.planTask()));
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

    /** When it ended, in whatever way; null before that, and for a run that ended before this was kept. */
    public Instant endedAt() {
        return endedAt;
    }

    /** Whether this run is that of an evaluation, without a work item. */
    public boolean trial() {
        return purpose == RunPurpose.TRIAL;
    }

    public RunPurpose purpose() {
        return purpose;
    }

    /** The run that this one repeats; null unless it is a replay. */
    public RunId replayOf() {
        return replayOf;
    }

    /** Who asked for the replay; null unless it is one. */
    public String requestedBy() {
        return requestedBy;
    }

    /** Null until the run ends, and if it was cancelled. */
    public RunOutcome result() {
        return result;
    }
}
