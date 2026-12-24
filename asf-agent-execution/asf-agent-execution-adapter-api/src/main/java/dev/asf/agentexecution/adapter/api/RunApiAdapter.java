package dev.asf.agentexecution.adapter.api;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.core.application.cancelruns.CancelRunsCommand;
import dev.asf.agentexecution.core.application.findchanges.FindChangesQuery;
import dev.asf.agentexecution.core.application.importchange.ImportChangeCommand;
import dev.asf.agentexecution.core.application.requestmerge.RequestMergeCommand;
import dev.asf.agentexecution.core.application.requestrun.RequestRunCommand;
import dev.asf.agentexecution.core.application.requestproposal.RequestProposalCommand;
import dev.asf.agentexecution.core.application.requesttrial.RequestTrialCommand;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link RunApi} to other contexts in the same process. */
public class RunApiAdapter implements RunApi {

    private final CommandBus commands;
    private final QueryBus queries;

    public RunApiAdapter(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @Override
    public void request(RunId runId, AgentTask task) {
        var response = commands.push(new RequestRunCommand(
                runId,
                new RunTask(
                        task.workItemId(), task.stage(), task.agentRole(), task.repository(), task.instructions(),
                        task.task(), null),
                task.merge()));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Override
    public void requestTrial(RunId runId, AgentTask task, String version, String baseCommit) {
        var response = commands.push(new RequestTrialCommand(
                runId,
                new RunTask(
                        task.workItemId(), task.stage(), task.agentRole(), task.repository(), task.instructions()),
                version,
                baseCommit));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Override
    public void requestProposal(RunId runId, AgentTask task) {
        var response = commands.push(new RequestProposalCommand(
                runId,
                new RunTask(
                        task.workItemId(), task.stage(), task.agentRole(), task.repository(), task.instructions())));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Override
    public void requestMerge(
            UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId, String repository) {
        var response = commands.push(new RequestMergeCommand(mergeId, workItemId, stage, task, runId, repository));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Override
    public void cancel(WorkItemId workItemId) {
        var response = commands.push(new CancelRunsCommand(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Override
    public void importChange(WorkItemId workItemId, UUID importId, CodeChange change) {
        var response = commands.push(new ImportChangeCommand(
                workItemId, importId, new RunChanges(change.baseCommit(), change.patch(), change.threeWay())));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Override
    public Optional<CodeChange> changes(WorkItemId workItemId) {
        DomainQueryResponse<RunChanges> response = queries.push(new FindChangesQuery(workItemId));
        return response.isSuccess()
                ? Optional.of(new CodeChange(
                        response.getResponse().baseCommit(),
                        response.getResponse().patch(),
                        response.getResponse().threeWay()))
                : Optional.empty();
    }
}
