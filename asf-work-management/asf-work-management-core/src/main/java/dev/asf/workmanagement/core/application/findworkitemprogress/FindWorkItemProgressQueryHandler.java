package dev.asf.workmanagement.core.application.findworkitemprogress;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.StagePosition;
import dev.asf.workmanagement.core.StagePosition.State;
import dev.asf.workmanagement.core.WorkItemDetails;
import dev.asf.workmanagement.core.WorkItemKind;
import dev.asf.workmanagement.core.WorkItemProgress;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** The orchestrator asks for the work item alone ({@code FindWorkItemQuery}), which needs no workflow. */
public class FindWorkItemProgressQueryHandler
        extends DomainQueryHandler<FindWorkItemProgressQuery, WorkItemProgress> {

    private final WorkItemRepository repository;
    private final Workflows workflows;

    public FindWorkItemProgressQueryHandler(WorkItemRepository repository, Workflows workflows) {
        this.repository = repository;
        this.workflows = workflows;
    }

    @Override
    public DomainQueryResponse<WorkItemProgress> handle(FindWorkItemProgressQuery query) {
        return repository
                .find(query.workItemId())
                .map(this::progress)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private WorkItemProgress progress(WorkItem workItem) {
        var stages = workflows.find(workItem.workflow()).map(CompiledWorkflow::stages).orElse(List.of());
        return new WorkItemProgress(
                // Every work item comes from an intent, so there is a requester.
                WorkItemDetails.from(workItem, repository.findRequester(workItem.intentId()).orElseThrow()),
                workItem.receivedAt(),
                kind(workItem, stages),
                workItem.allowedActions(),
                positions(workItem, stages));
    }

    /** Only a workflow for requests for tests checks that nothing but tests changed. */
    private static WorkItemKind kind(WorkItem workItem, List<Stage> stages) {
        if (workItem.diagnosisCommit() != null) {
            return WorkItemKind.DIAGNOSIS;
        }
        if (workItem.reviewNumber() != null) {
            return WorkItemKind.REVIEW;
        }
        return stages.stream()
                        .anyMatch(stage -> stage.exit() != null
                                && stage.exit().checks().contains(QualityCheck.TEST_ONLY))
                ? WorkItemKind.TESTS
                : WorkItemKind.CHANGE;
    }

    /** The stages before the current one are done and the later ones upcoming, also after work has returned. */
    private static List<StagePosition> positions(WorkItem workItem, List<Stage> stages) {
        var positions = new ArrayList<StagePosition>();
        // Before the first stage nothing is done.
        var state = workItem.passedAllStages() || workItem.stage() != null ? State.DONE : State.UPCOMING;
        for (var stage : stages) {
            var current = !workItem.passedAllStages() && stage.id().equals(workItem.stage());
            positions.add(new StagePosition(
                    stage.id(),
                    current ? State.CURRENT : state,
                    stage.gate() == null ? new TreeMap<>() : new TreeMap<>(stage.gate().approvers()),
                    stage.tasks() != null));
            if (current) {
                state = State.UPCOMING;
            }
        }
        return positions;
    }
}
