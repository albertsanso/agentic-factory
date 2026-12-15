package dev.asf.workmanagement.adapter.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import dev.asf.workmanagement.core.WorkItemDetails;
import dev.asf.workmanagement.core.application.awaitapproval.AwaitApprovalCommand;
import dev.asf.workmanagement.core.application.awaitdelivery.AwaitDeliveryCommand;
import dev.asf.workmanagement.core.application.blockworkitem.BlockWorkItemCommand;
import dev.asf.workmanagement.core.application.completeworkitem.CompleteWorkItemCommand;
import dev.asf.workmanagement.core.application.enterstage.EnterStageCommand;
import dev.asf.workmanagement.core.application.findworkitem.FindWorkItemQuery;
import dev.asf.workmanagement.core.application.requestchanges.RequestChangesCommand;
import dev.asf.workmanagement.core.application.rework.ReworkCommand;
import dev.asf.workmanagement.core.domain.model.Clarification;
import java.util.Optional;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link WorkItemApi} to other contexts in the same process. */
public class WorkItemApiAdapter implements WorkItemApi {

    private final CommandBus commands;
    private final QueryBus queries;

    public WorkItemApiAdapter(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @Override
    public Optional<WorkItemView> find(WorkItemId id) {
        DomainQueryResponse<WorkItemDetails> response = queries.push(new FindWorkItemQuery(id));
        return response.isSuccess() ? Optional.of(view(response.getResponse())) : Optional.empty();
    }

    @Override
    public boolean enterStage(WorkItemId id, String stage, RunId runId, RunId after) {
        return (Boolean) push(new EnterStageCommand(id, stage, runId, after));
    }

    @Override
    public boolean rework(WorkItemId id, String stage, RunId runId, RunId after) {
        return (Boolean) push(new ReworkCommand(id, stage, runId, after));
    }

    @Override
    public boolean awaitApproval(WorkItemId id, RunId runId) {
        return (Boolean) push(new AwaitApprovalCommand(id, runId));
    }

    @Override
    public boolean awaitDelivery(WorkItemId id, RunId runId) {
        return (Boolean) push(new AwaitDeliveryCommand(id, runId));
    }

    @Override
    public boolean requestChanges(WorkItemId id, String stage, RunId runId, RunId after, String comment) {
        return (Boolean) push(new RequestChangesCommand(id, stage, runId, after, comment));
    }

    @Override
    public void complete(WorkItemId id, RunId runId) {
        push(new CompleteWorkItemCommand(id, runId));
    }

    @Override
    public void block(WorkItemId id, RunId runId, String reason) {
        push(new BlockWorkItemCommand(id, runId, reason));
    }

    private Object push(DomainCommand command) {
        var response = commands.push(command);
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        return response.getResponse();
    }

    private static WorkItemView view(WorkItemDetails workItem) {
        return new WorkItemView(
                workItem.id(),
                workItem.repository(),
                workItem.description(),
                WorkItemStatus.valueOf(workItem.status().name()),
                workItem.stage(),
                workItem.blockedReason(),
                workItem.clarifications().stream()
                        .map(c -> new WorkItemView.Clarification(
                                c.stage(), c.question(), c.answer(), c.kind() == Clarification.Kind.REQUESTED_CHANGE))
                        .toList(),
                workItem.reworkRounds(),
                workItem.workflow(),
                workItem.requester(),
                workItem.delivering());
    }
}
