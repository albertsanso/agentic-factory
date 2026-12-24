package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.event.PlanCreatedEvent;
import dev.asf.workmanagement.core.domain.event.TasksBlockedEvent;
import dev.asf.workmanagement.core.domain.event.TasksFinishedEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the tasks of a work item and how far they are. It decides what may run and what is merged next. Runs and
 * merges have IDs that it chooses and keeps, so whoever carries out what it decided can do so again without harm.
 *
 * <p>The work item waits for one pass through the stage at a time ({@code pass}). A pass ends when all tasks are done, or
 * when nothing runs or can start and some are blocked, and it says so once.
 */
public class TaskPlan extends Entity {

    private final WorkItemId workItemId;
    private final String stage;
    private final RunId planRun;
    private final int maxParallel;
    private RunId pass;
    private boolean ended;
    private final Map<String, PlannedTask> tasks = new LinkedHashMap<>();
    private final Map<String, TaskProgress> progress = new LinkedHashMap<>();

    private TaskPlan(
            WorkItemId workItemId, String stage, RunId planRun, int maxParallel, RunId pass, boolean ended) {
        this.workItemId = Objects.requireNonNull(workItemId, "workItemId must not be null");
        this.stage = Objects.requireNonNull(stage, "stage must not be null");
        this.planRun = Objects.requireNonNull(planRun, "planRun must not be null");
        this.pass = Objects.requireNonNull(pass, "pass must not be null");
        if (maxParallel < 1) {
            throw new IllegalArgumentException("At least one task must be able to run: " + maxParallel);
        }
        this.maxParallel = maxParallel;
        this.ended = ended;
    }

    /** The run {@code planRun} wrote the plan, which was checked: known dependencies, no circle. */
    public static TaskPlan createNew(
            WorkItemId workItemId,
            String stage,
            RunId planRun,
            int maxParallel,
            RunId pass,
            List<PlannedTask> tasks) {
        if (tasks.isEmpty()) {
            throw new IllegalArgumentException("A plan needs at least one task");
        }
        var plan = new TaskPlan(workItemId, stage, planRun, maxParallel, pass, false);
        tasks.forEach(task -> plan.add(task, TaskProgress.NEW));
        plan.publishEvent(PlanCreatedEvent.of(workItemId, planRun, tasks.size()));
        return plan;
    }

    /** A plan loaded from storage: no events. Its tasks follow with {@link #add}. */
    public static TaskPlan createExisting(
            WorkItemId workItemId, String stage, RunId planRun, int maxParallel, RunId pass, boolean ended) {
        return new TaskPlan(workItemId, stage, planRun, maxParallel, pass, ended);
    }

    /** Adds a stored task, in the order of the plan. */
    public void add(PlannedTask task, TaskProgress stands) {
        if (tasks.putIfAbsent(task.id(), task) != null) {
            throw new IllegalArgumentException("The task " + task.id() + " is there already");
        }
        progress.put(task.id(), stands);
    }

    /**
     * The work item waits for the pass {@code next} now. If the last one ended because of blocked tasks, a person wants
     * those to go on; otherwise the work was only paused, and they stay blocked until the others have ended.
     */
    public void enter(RunId next) {
        if (next.equals(pass)) {
            return;
        }
        pass = next;
        if (ended && hasOpenTasks()) {
            ended = false;
            progress.replaceAll((_, task) -> task.state() == TaskState.BLOCKED ? task.resumed() : task);
        }
    }

    /** Takes note of an outcome. One that nobody waits for, as it is late or repeated, changes nothing. */
    public void record(String id, TaskOutcome outcome) {
        progress.computeIfPresent(id, (_, task) -> switch (outcome) {
            case TaskOutcome.Succeeded(var run) -> task.runs(run) ? task.succeeded() : task;
            case TaskOutcome.Failed(var run, var reason) -> task.runs(run) ? task.blocked(reason) : task;
            case TaskOutcome.Merged(var merge) -> task.merges(merge) ? task.merged() : task;
            case TaskOutcome.Conflicted(var merge, var files) -> task.merges(merge) ? task.conflicted(files) : task;
            case TaskOutcome.MergeFailed(var merge, var reason) -> task.merges(merge) ? task.blocked(reason) : task;
        });
    }

    /**
     * Starts what can start, chooses the next merge, and ends the pass if there is nothing left to do.
     *
     * @param mayStart asked only if a run could start; if it says no, that run stays ready, and the pass open
     */
    public void advance(BooleanSupplier mayStart) {
        if (ended) {
            return;
        }
        if (nextToStart().isPresent() && mayStart.getAsBoolean()) {
            for (var next = nextToStart(); next.isPresent(); next = nextToStart()) {
                start(next.get());
            }
        }
        nextToMerge().ifPresent(id -> progress.computeIfPresent(id, (_, task) -> task.merging(UUID.randomUUID())));
        if (progress.values().stream().anyMatch(TaskProgress::active) || nextToStart().isPresent()) {
            return;
        }
        ended = true;
        publishEvent(
                hasOpenTasks()
                        ? TasksBlockedEvent.of(workItemId, stage, pass, blockedReason())
                        : TasksFinishedEvent.of(workItemId, stage, pass));
    }

    /** One that resolves a conflict has a place already; the others need a free one and what they depend on. */
    private Optional<String> nextToStart() {
        var conflict = first(TaskProgress::inConflict);
        if (conflict.isPresent()) {
            return conflict;
        }
        if (progress.values().stream().filter(TaskProgress::active).count() >= maxParallel) {
            return Optional.empty();
        }
        var done = done();
        return tasks.values().stream()
                .filter(task -> progress.get(task.id()).state() == TaskState.WAITING)
                .filter(task -> done.containsAll(task.dependsOn()))
                .map(PlannedTask::id)
                .findFirst();
    }

    private void start(String id) {
        var run = new RunId(UUID.randomUUID());
        progress.computeIfPresent(
                id, (_, task) -> task.inConflict() ? task.resolving(run) : task.started(run, done()));
    }

    /**
     * One at a time, so that each merge meets the result of the one before. While an agent resolves a conflict nothing
     * else is merged: what it resolves is then still what its result is merged into.
     */
    private Optional<String> nextToMerge() {
        var busy = progress.values().stream()
                .anyMatch(task -> task.state() == TaskState.MERGING && task.merge() != null
                        || task.state() == TaskState.RUNNING && task.resolving());
        if (busy) {
            return Optional.empty();
        }
        return first(task -> task.state() == TaskState.MERGING && task.resolving())
                .or(() -> first(task -> task.state() == TaskState.MERGING));
    }

    private Optional<String> first(java.util.function.Predicate<TaskProgress> condition) {
        return progress.entrySet().stream()
                .filter(entry -> condition.test(entry.getValue()))
                .map(Map.Entry::getKey)
                .findFirst();
    }

    private List<String> done() {
        return progress.entrySet().stream()
                .filter(entry -> entry.getValue().state() == TaskState.DONE)
                .map(Map.Entry::getKey)
                .toList();
    }

    /** Names every blocked task with its reason, as a person answers for all of them at once. */
    private String blockedReason() {
        var blocked = new ArrayList<String>();
        progress.forEach((id, task) -> {
            if (task.state() == TaskState.BLOCKED) {
                blocked.add("Task %s (%s): %s".formatted(id, tasks.get(id).title().strip(), task.reason()));
            }
        });
        return "%d of %d tasks %s blocked.\n\n%s".formatted(
                blocked.size(), tasks.size(), blocked.size() == 1 ? "is" : "are",
                blocked.stream().collect(Collectors.joining("\n\n")));
    }

    public boolean hasOpenTasks() {
        return progress.values().stream().anyMatch(task -> task.state() != TaskState.DONE);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    /** The run that wrote the plan. */
    public RunId planRun() {
        return planRun;
    }

    public int maxParallel() {
        return maxParallel;
    }

    /** What the work item waits for in place of a run. */
    public RunId pass() {
        return pass;
    }

    /** Whether the pass has ended, and said so. */
    public boolean ended() {
        return ended;
    }

    /** In the order of the plan. */
    public List<PlannedTask> tasks() {
        return List.copyOf(tasks.values());
    }

    public TaskProgress progress(String id) {
        return progress.get(id);
    }
}
