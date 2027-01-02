package dev.asf.workmanagement.persistence.workitem;

import dev.asf.workmanagement.core.domain.model.Clarification;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import java.util.ArrayList;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
class WorkItemToWorkItemJPAMapper implements Function<WorkItem, WorkItemJPA> {

    @Override
    public WorkItemJPA apply(WorkItem workItem) {
        if (workItem == null) {
            return null;
        }
        var jpa = new WorkItemJPA();
        jpa.id = workItem.id().value();
        jpa.intentId = workItem.intentId();
        jpa.repository = workItem.repository();
        jpa.project = workItem.project();
        jpa.workflowName = workItem.workflow().name();
        jpa.workflowVersion = workItem.workflow().version();
        jpa.description = workItem.description();
        jpa.status = workItem.status();
        jpa.stage = workItem.stage();
        jpa.blockedReason = workItem.blockedReason();
        jpa.runId = workItem.runId() == null ? null : workItem.runId().value();
        jpa.dueStage = workItem.dueStage();
        jpa.reworkRounds = workItem.reworkRounds();
        jpa.awaitingApproval = workItem.awaitingApproval();
        jpa.delivering = workItem.delivering();
        jpa.inReview = workItem.inReview();
        jpa.reviewNumber = workItem.reviewNumber();
        jpa.reviewUrl = workItem.reviewUrl();
        jpa.diagnosisCommit = workItem.diagnosisCommit();
        jpa.incidentCommit = workItem.incidentCommit();
        var requirement = workItem.requirement();
        if (requirement != null) {
            jpa.requirement = requirement.requirement();
            jpa.requirementVersion = requirement.version();
            jpa.requirementSlice = requirement.slice();
            jpa.requirementCriteria = requirement.criteria().toArray(String[]::new);
            jpa.requirementIteration = requirement.iteration();
        }
        var campaign = workItem.campaign();
        if (campaign != null) {
            jpa.campaign = campaign.campaign();
            jpa.fromBrief = campaign.fromBrief();
        }
        // A mutable list: merging it into the loaded row changes its content.
        jpa.clarifications = workItem.clarifications().stream()
                .map(WorkItemToWorkItemJPAMapper::row)
                .collect(Collectors.toCollection(ArrayList::new));
        return jpa;
    }

    private static ClarificationJPA row(Clarification clarification) {
        var jpa = new ClarificationJPA();
        jpa.stage = clarification.stage();
        jpa.question = clarification.question();
        jpa.answer = clarification.answer();
        jpa.kind = clarification.kind();
        return jpa;
    }
}
