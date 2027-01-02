package dev.asf.workmanagement.persistence.workitem;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.CampaignLink;
import dev.asf.workmanagement.core.domain.model.Clarification;
import dev.asf.workmanagement.core.domain.model.RequirementLink;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import java.util.List;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
class WorkItemJPAToWorkItemMapper implements Function<WorkItemJPA, WorkItem> {

    @Override
    public WorkItem apply(WorkItemJPA jpa) {
        return jpa == null
                ? null
                : WorkItem.createExisting(
                        new WorkItemId(jpa.id),
                        jpa.intentId,
                        jpa.repository,
                        jpa.project,
                        jpa.description,
                        jpa.status,
                        jpa.stage,
                        jpa.blockedReason,
                        jpa.runId == null ? null : new RunId(jpa.runId),
                        jpa.dueStage,
                        jpa.reworkRounds,
                        jpa.clarifications.stream()
                                .map(c -> new Clarification(c.stage, c.question, c.answer, c.kind))
                                .toList(),
                        new WorkflowRef(jpa.workflowName, jpa.workflowVersion),
                        jpa.awaitingApproval,
                        jpa.delivering,
                        jpa.inReview,
                        jpa.receivedAt)
                        .urgent(jpa.urgentReason)
                        .reviewing(jpa.reviewNumber, jpa.reviewUrl)
                        .diagnosing(jpa.diagnosisCommit)
                        .analysing(jpa.incidentCommit)
                        .inCampaign(jpa.campaign == null
                                ? null
                                : new CampaignLink(jpa.campaign, Boolean.TRUE.equals(jpa.fromBrief)))
                        .implementing(jpa.requirement == null
                                ? null
                                : new RequirementLink(
                                        jpa.requirement,
                                        jpa.requirementVersion,
                                        jpa.requirementSlice,
                                        List.of(jpa.requirementCriteria),
                                        jpa.requirementIteration));
    }
}
