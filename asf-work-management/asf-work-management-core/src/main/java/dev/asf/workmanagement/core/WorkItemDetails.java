package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.Clarification;
import dev.asf.workmanagement.core.domain.model.IssueLink;
import dev.asf.workmanagement.core.domain.model.RequirementLink;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.util.List;

/** {@code stage} is null until the first stage starts; {@code blockedReason} is set only when blocked. */
public record WorkItemDetails(
        WorkItemId id,
        String repository,
        String project,
        String description,
        WorkItemStatus status,
        String stage,
        String blockedReason,
        List<Clarification> clarifications,
        int reworkRounds,
        WorkflowRef workflow,
        String requester,
        boolean delivering,
        boolean inReview,
        Integer reviewNumber,
        String reviewUrl,
        RequirementLink requirement,
        String urgentReason,
        IssueLink issue,
        String question) {

    /** {@code issue} is null unless an issue asked for the work. */
    public static WorkItemDetails from(WorkItem workItem, String requester, IssueLink issue) {
        return new WorkItemDetails(
                workItem.id(),
                workItem.repository(),
                workItem.project(),
                workItem.description(),
                workItem.status(),
                workItem.stage(),
                workItem.blockedReason(),
                workItem.clarifications(),
                workItem.reworkRounds(),
                workItem.workflow(),
                requester,
                workItem.delivering(),
                workItem.inReview(),
                workItem.reviewNumber(),
                workItem.reviewUrl(),
                workItem.requirement(),
                workItem.urgentReason(),
                issue,
                workItem.openQuestion());
    }
}
