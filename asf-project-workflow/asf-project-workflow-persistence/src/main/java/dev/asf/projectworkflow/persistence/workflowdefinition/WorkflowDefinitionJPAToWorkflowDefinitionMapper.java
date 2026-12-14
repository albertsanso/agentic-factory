package dev.asf.projectworkflow.persistence.workflowdefinition;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
class WorkflowDefinitionJPAToWorkflowDefinitionMapper
        implements Function<WorkflowDefinitionJPA, WorkflowDefinition> {

    @Override
    public WorkflowDefinition apply(WorkflowDefinitionJPA row) {
        return new WorkflowDefinition(
                new WorkflowRef(row.key.name(), row.key.version()),
                row.stages.stream()
                        .map(stage -> new Stage(
                                stage.stageId,
                                stage.agentRole,
                                stage.reworkStage == null
                                        ? null
                                        : new Rework(stage.reworkStage, stage.reworkMaxRounds)))
                        .toList());
    }
}
