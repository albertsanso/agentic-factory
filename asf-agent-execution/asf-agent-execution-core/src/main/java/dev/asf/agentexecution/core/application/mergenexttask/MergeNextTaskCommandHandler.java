package dev.asf.agentexecution.core.application.mergenexttask;

import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.TaskChanges;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.port.TaskMergeRepository;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxMerge;
import dev.asf.execution.api.SandboxSpec;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Merges the changes of a task into the change of its work item. If nothing was merged since the task started, its
 * change is the new change, and no sandbox is needed. Otherwise Git merges the two in a fresh sandbox, as it never runs
 * on what an agent wrote anywhere else.
 *
 * <p>Whoever requests merges asks for one of a work item at a time, so the change of the work item stays as it is during
 * one. The result is stored in the transaction that ends the merge: one that was withdrawn, or taken over by a later
 * attempt, stores nothing.
 */
public class MergeNextTaskCommandHandler extends DomainCommandHandler<MergeNextTaskCommand> {

    private static final Logger log = LoggerFactory.getLogger(MergeNextTaskCommandHandler.class);

    private final TaskMergeRepository merges;
    private final TaskChanges changes;
    private final StageReports reports;
    private final RunArtifacts artifacts;
    private final SandboxApi sandboxes;
    private final SandboxCleaner cleaner;
    private final Clock clock;
    private final Duration lease;
    private final Duration retryAfter;
    private final int maxAttempts;

    /**
     * @param lease how long an attempt may take before another one takes over; longer than a sandbox needs
     * @param retryAfter how long to wait after an attempt that met temporary trouble
     */
    public MergeNextTaskCommandHandler(
            TaskMergeRepository merges,
            TaskChanges changes,
            StageReports reports,
            RunArtifacts artifacts,
            SandboxApi sandboxes,
            SandboxCleaner cleaner,
            Clock clock,
            Duration lease,
            Duration retryAfter,
            int maxAttempts) {
        this.merges = merges;
        this.changes = changes;
        this.reports = reports;
        this.artifacts = artifacts;
        this.sandboxes = sandboxes;
        this.cleaner = cleaner;
        this.clock = clock;
        this.lease = lease;
        this.retryAfter = retryAfter;
        this.maxAttempts = maxAttempts;
    }

    @Override
    public DomainCommandResponse handle(MergeNextTaskCommand command) {
        var now = clock.instant();
        var started = new AtomicBoolean();
        var next = merges.updateNextDue(now, merge -> started.set(merge.claim(now, now.plus(lease), maxAttempts)));
        if (next.isEmpty()) {
            return DomainCommandResponse.failResponse("No merge is due");
        }
        if (started.get()) {
            merge(next.get(), next.get().attempt());
        }
        return DomainCommandResponse.successResponse(next.get().id());
    }

    private void merge(TaskMerge merge, int attempt) {
        try {
            var run = changes.runOf(merge);
            var start = run.task().start();
            var ours = reports.newest(merge.workItemId()).orElse(null);
            if (ours == null || Objects.equals(ours.changeSet(), start.changeSet())) {
                merged(merge, attempt, changes.theirs(run));
            } else {
                inSandbox(merge, attempt, ours);
            }
        } catch (SandboxException e) {
            if (e.reason() == Reason.REJECTED) {
                merges.update(merge.id(), current -> current.failed(attempt, e.getMessage()));
            } else {
                postpone(merge, attempt, e);
            }
        } catch (RuntimeException e) {
            // Of the database, say: worth another attempt, and a person sees the reason if none helps.
            postpone(merge, attempt, e);
        }
    }

    private void postpone(TaskMerge merge, int attempt, RuntimeException e) {
        log.warn("Merge {} did not succeed in attempt {}: {}", merge.id(), attempt, e.toString());
        merges.update(merge.id(), current -> current.postpone(
                attempt,
                clock.instant().plus(retryAfter),
                maxAttempts,
                "The changes could not be merged: " + (e.getMessage() == null ? e.toString() : e.getMessage())));
    }

    private void inSandbox(TaskMerge merge, int attempt, RunStart ours) {
        var sandbox = new SandboxId(merge.sandboxOwner(), attempt);
        try {
            var start = reports.changes(ours);
            var theirs = changes.startingMerge(merge);
            sandboxes.create(new SandboxSpec(
                    sandbox,
                    merge.repository(),
                    new ChangeSet(start.baseCommit(), start.patch()),
                    new SandboxMerge(theirs.ancestor(), theirs.theirs())));
            // Before the changes are collected, which ends the conflicts in the index.
            List<String> conflicts = sandboxes.conflicts(sandbox);
            if (!conflicts.isEmpty()) {
                merges.update(merge.id(), current -> current.conflicted(attempt, ours, conflicts));
                return;
            }
            var result = sandboxes.changes(sandbox)
                    .orElseThrow(() -> new SandboxException(
                            Reason.LOST, "The sandbox was lost before its changes were collected"));
            merged(merge, attempt, new RunChanges(result.baseCommit(), result.patch()));
        } finally {
            cleaner.destroy(sandbox);
        }
    }

    private void merged(TaskMerge merge, int attempt, RunChanges result) {
        merges.update(merge.id(), current -> {
            var merged = current.merged(attempt);
            if (merged) {
                artifacts.storeMergedChanges(current, result);
            }
            return merged;
        });
    }
}
