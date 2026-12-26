package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.AttemptEndedEvent;
import dev.asf.agentexecution.core.domain.event.TaskMergeConflictEvent;
import dev.asf.agentexecution.core.domain.event.TaskMergeFailedEvent;
import dev.asf.agentexecution.core.domain.event.TaskMergedEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: brings the changes of one ended run of a task into the change of its work item. As with a run,
 * {@code attempt} identifies who works on it, and what an ended attempt asks for has no effect. The sandbox of an attempt
 * has the ID of the merge in place of that of a run, and is removed like one ({@link AttemptEndedEvent}).
 */
public class TaskMerge extends Entity {

    private final UUID id;
    private final WorkItemId workItemId;
    private final String stage;
    private final String task;
    private final RunId runId;
    private final String repository;
    private TaskMergeStatus status;
    private int attempt;
    private Instant dueAt;
    private RunStart ours;
    private List<String> files;

    private TaskMerge(
            UUID id,
            WorkItemId workItemId,
            String stage,
            String task,
            RunId runId,
            String repository,
            TaskMergeStatus status,
            int attempt,
            Instant dueAt,
            RunStart ours,
            List<String> files) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.workItemId = Objects.requireNonNull(workItemId, "workItemId must not be null");
        this.stage = Objects.requireNonNull(stage, "stage must not be null");
        this.task = Objects.requireNonNull(task, "task must not be null");
        this.runId = Objects.requireNonNull(runId, "runId must not be null");
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.attempt = attempt;
        this.dueAt = Objects.requireNonNull(dueAt, "dueAt must not be null");
        this.ours = ours;
        this.files = List.copyOf(files);
    }

    public static TaskMerge createNew(
            UUID id, WorkItemId workItemId, String stage, String task, RunId runId, String repository, Instant now) {
        return new TaskMerge(
                id, workItemId, stage, task, runId, repository, TaskMergeStatus.PENDING, 0, now, null, List.of());
    }

    public static TaskMerge createExisting(
            UUID id,
            WorkItemId workItemId,
            String stage,
            String task,
            RunId runId,
            String repository,
            TaskMergeStatus status,
            int attempt,
            Instant dueAt,
            RunStart ours,
            List<String> files) {
        return new TaskMerge(
                id, workItemId, stage, task, runId, repository, status, attempt, dueAt, ours, files);
    }

    /**
     * Starts the next attempt, which holds the merge until {@code until}. After the last allowed one the merge fails
     * instead: whoever did it never came back. Returns whether an attempt started.
     */
    public boolean claim(Instant now, Instant until, int maxAttempts) {
        if (status != TaskMergeStatus.PENDING || dueAt.isAfter(now)) {
            throw new IllegalStateException("Merge " + id + " is not due");
        }
        attemptEnded();
        if (attempt >= maxAttempts) {
            fail("The changes could not be merged in %d attempts".formatted(maxAttempts));
            return false;
        }
        attempt++;
        dueAt = Objects.requireNonNull(until, "until must not be null");
        return true;
    }

    public boolean isHeldBy(int attempt) {
        return status == TaskMergeStatus.PENDING && this.attempt == attempt;
    }

    /** Returns false if the attempt has ended, and then nothing may be stored for it. */
    public boolean merged(int attempt) {
        if (!isHeldBy(attempt)) {
            return false;
        }
        attemptEnded();
        status = TaskMergeStatus.MERGED;
        publishEvent(TaskMergedEvent.of(id, workItemId, stage, task, runId));
        return true;
    }

    /** {@code ours} is the change of the work item that the task conflicts with, in {@code files}. */
    public boolean conflicted(int attempt, RunStart ours, List<String> files) {
        if (!isHeldBy(attempt)) {
            return false;
        }
        attemptEnded();
        status = TaskMergeStatus.CONFLICT;
        this.ours = Objects.requireNonNull(ours, "ours must not be null");
        this.files = List.copyOf(files);
        publishEvent(TaskMergeConflictEvent.of(id, workItemId, stage, task, runId, this.files));
        return true;
    }

    /** The attempt met temporary trouble. Another one follows at {@code next}, unless this was the last allowed one. */
    public boolean postpone(int attempt, Instant next, int maxAttempts, String reason) {
        if (!isHeldBy(attempt)) {
            return false;
        }
        if (attempt >= maxAttempts) {
            return failed(attempt, reason);
        }
        dueAt = Objects.requireNonNull(next, "next must not be null");
        return true;
    }

    /** The changes can never be merged as they are. */
    public boolean failed(int attempt, String reason) {
        if (!isHeldBy(attempt)) {
            return false;
        }
        attemptEnded();
        fail(reason);
        return true;
    }

    private void fail(String reason) {
        status = TaskMergeStatus.FAILED;
        publishEvent(TaskMergeFailedEvent.of(id, workItemId, stage, task, runId, reason));
    }

    /** Ends a merge without an event: nobody waits for its outcome. */
    public boolean withdraw() {
        if (status != TaskMergeStatus.PENDING) {
            return false;
        }
        attemptEnded();
        status = TaskMergeStatus.WITHDRAWN;
        return true;
    }

    private void attemptEnded() {
        if (attempt > 0) {
            publishEvent(AttemptEndedEvent.of(sandboxOwner(), attempt, Instant.now()));
        }
    }

    /** The merge in the place of a run, for the ID of its sandboxes. */
    public RunId sandboxOwner() {
        return new RunId(id);
    }

    public UUID id() {
        return id;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public String task() {
        return task;
    }

    /** The run whose changes are merged. */
    public RunId runId() {
        return runId;
    }

    public String repository() {
        return repository;
    }

    public TaskMergeStatus status() {
        return status;
    }

    public int attempt() {
        return attempt;
    }

    /** When it can be claimed next: the end of the time of the current attempt, or of a pause after a failed one. */
    public Instant dueAt() {
        return dueAt;
    }

    /** The change of the work item that the task conflicted with, or null. */
    public RunStart ours() {
        return ours;
    }

    /** The files in conflict, or none. */
    public List<String> files() {
        return files;
    }
}
