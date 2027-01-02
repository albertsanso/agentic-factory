package dev.asf.workmanagement.adapter.api;

import dev.asf.workmanagement.core.application.awaitaction.AwaitActionCommand;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.BriefView;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.core.WorkItemBrief;
import dev.asf.workmanagement.core.application.findworkitembrief.FindWorkItemBriefQuery;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import dev.asf.workmanagement.core.WorkItemDetails;
import dev.asf.workmanagement.core.application.awaitapproval.AwaitApprovalCommand;
import dev.asf.workmanagement.core.application.awaitreview.AwaitReviewCommand;
import dev.asf.workmanagement.core.application.blockinreview.BlockInReviewCommand;
import dev.asf.workmanagement.core.application.closeworkitem.CloseWorkItemCommand;
import dev.asf.workmanagement.core.application.mergeworkitem.MergeWorkItemCommand;
import dev.asf.workmanagement.core.application.revisework.ReviseWorkCommand;
import dev.asf.workmanagement.core.application.awaitdelivery.AwaitDeliveryCommand;
import dev.asf.workmanagement.core.application.blockworkitem.BlockWorkItemCommand;
import dev.asf.workmanagement.core.application.completeworkitem.CompleteWorkItemCommand;
import dev.asf.workmanagement.core.application.enterstage.EnterStageCommand;
import dev.asf.workmanagement.core.application.findworkitem.FindWorkItemQuery;
import dev.asf.workmanagement.core.application.requestchanges.RequestChangesCommand;
import dev.asf.workmanagement.core.application.rework.ReworkCommand;
import dev.asf.workmanagement.core.domain.model.Clarification;
import dev.asf.workmanagement.core.domain.model.RequirementLink;
import java.util.List;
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
    public Optional<BriefView> brief(WorkItemId id) {
        DomainQueryResponse<WorkItemBrief> response = queries.push(new FindWorkItemBriefQuery(id));
        if (!response.isSuccess()) {
            return Optional.empty();
        }
        var found = response.getResponse();
        var brief = found.brief().brief();
        return Optional.of(new BriefView(
                found.link().campaign(),
                found.link().fromBrief(),
                brief.title(),
                brief.instructions(),
                brief.criteria().stream()
                        .map(criterion -> new BriefView.Criterion(criterion.id(), criterion.text()))
                        .toList(),
                brief.sha256(),
                found.brief().approvedBy(),
                found.brief().approvedAt()));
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
    public Optional<RunId> awaitAction(WorkItemId id, RunId runId) {
        return Optional.ofNullable((RunId) push(new AwaitActionCommand(id, runId)));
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
    public void block(WorkItemId id, RunId runId, String reason, List<String> roundsUsedBy) {
        push(new BlockWorkItemCommand(id, runId, reason, roundsUsedBy));
    }

    @Override
    public boolean inReview(WorkItemId id, RunId runId) {
        return (Boolean) push(new AwaitReviewCommand(id, runId));
    }

    @Override
    public boolean revise(
            WorkItemId id,
            String stage,
            RunId runId,
            RunId after,
            WorkItemView.Clarification.Kind kind,
            String text,
            boolean countsAsRound) {
        return (Boolean) push(new ReviseWorkCommand(id, stage, runId, after, kindOf(kind), text, countsAsRound));
    }

    @Override
    public void blockInReview(
            WorkItemId id,
            RunId after,
            String stage,
            String reason,
            WorkItemView.Clarification.Kind kind,
            String text,
            List<String> roundsUsedBy) {
        push(new BlockInReviewCommand(id, after, stage, reason, kindOf(kind), text, roundsUsedBy));
    }

    @Override
    public void merged(WorkItemId id) {
        push(new MergeWorkItemCommand(id));
    }

    @Override
    public void closed(WorkItemId id, String reason) {
        push(new CloseWorkItemCommand(id, reason));
    }

    private static Clarification.Kind kindOf(WorkItemView.Clarification.Kind kind) {
        return Clarification.Kind.valueOf(kind.name());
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
                workItem.project(),
                workItem.description(),
                WorkItemStatus.valueOf(workItem.status().name()),
                workItem.stage(),
                workItem.blockedReason(),
                workItem.clarifications().stream()
                        .map(c -> new WorkItemView.Clarification(
                                c.stage(),
                                c.question(),
                                c.answer(),
                                WorkItemView.Clarification.Kind.valueOf(c.kind().name())))
                        .toList(),
                workItem.reworkRounds(),
                workItem.workflow(),
                workItem.requester(),
                workItem.delivering(),
                workItem.inReview(),
                requirement(workItem.requirement()),
                workItem.issue() == null
                        ? null
                        : new WorkItemView.Issue(
                                workItem.issue().url(),
                                workItem.issue().number(),
                                workItem.issue().account(),
                                workItem.issue().labelledAt()),
                workItem.question());
    }

    private static WorkItemView.Requirement requirement(RequirementLink link) {
        return link == null
                ? null
                : new WorkItemView.Requirement(
                        link.requirement(), link.version(), link.slice(), link.criteria(), link.iteration());
    }
}
