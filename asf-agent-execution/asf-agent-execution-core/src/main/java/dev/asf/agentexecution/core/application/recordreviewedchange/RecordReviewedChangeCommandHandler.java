package dev.asf.agentexecution.core.application.recordreviewedchange;

import dev.asf.agentexecution.core.domain.model.ReviewedChange;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.ReviewedChanges;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemApi;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Only the role of the stage to which defects return answers for a change, so that an agent that only added tests does
 * not answer for the code. A work item without a version for that role counts against none.
 */
public class RecordReviewedChangeCommandHandler extends DomainCommandHandler<RecordReviewedChangeCommand> {

    private final ReviewedChanges reviews;
    private final AgentPinRepository pins;
    private final WorkItemApi workItems;
    private final Workflows workflows;
    private final Clock clock;

    public RecordReviewedChangeCommandHandler(
            ReviewedChanges reviews,
            AgentPinRepository pins,
            WorkItemApi workItems,
            Workflows workflows,
            Clock clock) {
        this.reviews = reviews;
        this.pins = pins;
        this.workItems = workItems;
        this.workflows = workflows;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RecordReviewedChangeCommand command) {
        var workItem = workItems.find(command.workItemId())
                .orElseThrow(() -> new IllegalStateException("There is no work item " + command.workItemId()));
        var workflow = workflows.find(workItem.workflow())
                .orElseThrow(() -> new IllegalStateException("There is no workflow " + workItem.workflow()));
        pins.find(command.workItemId(), workflow.feedbackStage().agentRole()).ifPresent(pin -> reviews.add(
                new ReviewedChange(
                        command.workItemId(), pin.role(), pin.version(), command.defect(), clock.instant())));
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
