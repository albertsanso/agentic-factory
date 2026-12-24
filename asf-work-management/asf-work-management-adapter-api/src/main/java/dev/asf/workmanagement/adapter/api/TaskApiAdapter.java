package dev.asf.workmanagement.adapter.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.TaskApi;
import dev.asf.workmanagement.api.TaskView;
import dev.asf.workmanagement.api.TaskWork;
import dev.asf.workmanagement.core.TaskDetails;
import dev.asf.workmanagement.core.TaskRequests;
import dev.asf.workmanagement.core.application.entertasks.EnterTasksCommand;
import dev.asf.workmanagement.core.application.findtaskpass.FindTaskPassQuery;
import dev.asf.workmanagement.core.application.findtasks.FindTasksQuery;
import dev.asf.workmanagement.core.application.recordtaskoutcome.RecordTaskOutcomeCommand;
import dev.asf.workmanagement.core.domain.model.PlannedTask;
import dev.asf.workmanagement.core.domain.model.TaskOutcome;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link TaskApi} to other contexts in the same process. */
public class TaskApiAdapter implements TaskApi {

    private final CommandBus commands;
    private final QueryBus queries;

    public TaskApiAdapter(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @Override
    public boolean runsTasks(WorkItemId id, RunId pass) {
        DomainQueryResponse<Boolean> response = queries.push(new FindTaskPassQuery(id, pass));
        return response.getResponse();
    }

    @Override
    public TaskWork enter(WorkItemId id, String stage, RunId pass, int maxParallel, NewPlan plan) {
        return push(new EnterTasksCommand(
                id,
                stage,
                pass,
                maxParallel,
                plan.runId(),
                plan.tasks().stream()
                        .map(task -> new PlannedTask(task.id(), task.title(), task.dependsOn(), task.criteria()))
                        .toList()));
    }

    @Override
    public TaskWork succeeded(WorkItemId id, String task, RunId runId) {
        return record(id, task, new TaskOutcome.Succeeded(runId));
    }

    @Override
    public TaskWork failed(WorkItemId id, String task, RunId runId, String reason) {
        return record(id, task, new TaskOutcome.Failed(runId, reason));
    }

    @Override
    public TaskWork merged(WorkItemId id, String task, UUID mergeId) {
        return record(id, task, new TaskOutcome.Merged(mergeId));
    }

    @Override
    public TaskWork conflicted(WorkItemId id, String task, UUID mergeId, List<String> files) {
        return record(id, task, new TaskOutcome.Conflicted(mergeId, files));
    }

    @Override
    public TaskWork mergeFailed(WorkItemId id, String task, UUID mergeId, String reason) {
        return record(id, task, new TaskOutcome.MergeFailed(mergeId, reason));
    }

    private TaskWork record(WorkItemId id, String task, TaskOutcome outcome) {
        return push(new RecordTaskOutcomeCommand(id, task, outcome));
    }

    @Override
    public List<TaskView> tasks(WorkItemId id) {
        DomainQueryResponse<List<TaskDetails>> response = queries.push(new FindTasksQuery(id));
        if (!response.isSuccess()) {
            throw new IllegalStateException("Work item not found: " + id);
        }
        return response.getResponse().stream().map(TaskApiAdapter::view).toList();
    }

    private static TaskView view(TaskDetails details) {
        var task = details.task();
        var progress = details.progress();
        return new TaskView(
                task.id(),
                task.title(),
                task.dependsOn(),
                task.criteria(),
                TaskView.State.valueOf(progress.state().name()),
                progress.reason(),
                progress.runs(),
                progress.included());
    }

    private TaskWork push(DomainCommand command) {
        var response = commands.push(command);
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        var requests = (TaskRequests) response.getResponse();
        var merge = requests.merge();
        return new TaskWork(
                requests.runs().stream()
                        .map(run -> new TaskWork.Run(run.task(), run.run(), run.resolves(), run.files()))
                        .toList(),
                merge == null ? null : new TaskWork.Merge(merge.id(), merge.task(), merge.run()));
    }
}
