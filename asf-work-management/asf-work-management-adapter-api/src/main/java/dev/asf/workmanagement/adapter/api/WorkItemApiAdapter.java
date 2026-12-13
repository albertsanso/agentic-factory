package dev.asf.workmanagement.adapter.api;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import dev.asf.workmanagement.core.WorkItemDetails;
import dev.asf.workmanagement.core.application.blockworkitem.BlockWorkItemCommand;
import dev.asf.workmanagement.core.application.completeworkitem.CompleteWorkItemCommand;
import dev.asf.workmanagement.core.application.enterstage.EnterStageCommand;
import dev.asf.workmanagement.core.application.findworkitem.FindWorkItemQuery;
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
    public void enterStage(WorkItemId id, String stage) {
        push(new EnterStageCommand(id, stage));
    }

    @Override
    public void complete(WorkItemId id) {
        push(new CompleteWorkItemCommand(id));
    }

    @Override
    public void block(WorkItemId id, String reason) {
        push(new BlockWorkItemCommand(id, reason));
    }

    private void push(DomainCommand command) {
        var response = commands.push(command);
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    private static WorkItemView view(WorkItemDetails workItem) {
        return new WorkItemView(
                workItem.id(),
                workItem.repository(),
                workItem.description(),
                WorkItemStatus.valueOf(workItem.status().name()),
                workItem.stage(),
                workItem.blockedReason());
    }
}
