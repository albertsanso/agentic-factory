package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.TaskMergeRepository;
import java.util.UUID;

/** The sides of a merge, found by the run whose changes are merged. */
public class TaskChanges {

    private final RunRepository runs;
    private final TaskMergeRepository merges;
    private final StageReports reports;
    private final RunArtifacts artifacts;

    public TaskChanges(
            RunRepository runs, TaskMergeRepository merges, StageReports reports, RunArtifacts artifacts) {
        this.runs = runs;
        this.merges = merges;
        this.reports = reports;
        this.artifacts = artifacts;
    }

    /** The run whose changes are merged; it has ended and has a pinned start. */
    public Run runOf(TaskMerge merge) {
        var run = runs.find(merge.runId())
                .orElseThrow(() -> new IllegalStateException("There is no run " + merge.runId().value()));
        if (run.task().start() == null) {
            throw new IllegalStateException("Run " + merge.runId().value() + " did not work on a task");
        }
        return run;
    }

    /** Those of the state that it started from if it never opened a sandbox, and so changed nothing. */
    public RunChanges theirs(Run run) {
        return artifacts.changesOfTask(run).orElseGet(() -> reports.changes(run.task().start()));
    }

    public StartingMerge startingMerge(UUID mergeId) {
        return startingMerge(merges.find(mergeId)
                .orElseThrow(() -> new IllegalStateException("There is no merge " + mergeId)));
    }

    public StartingMerge startingMerge(TaskMerge merge) {
        var run = runOf(merge);
        return new StartingMerge(reports.changes(run.task().start()).patch(), theirs(run).patch());
    }
}
