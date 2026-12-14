package dev.asf.projectworkflow.persistence.workflowdefinition;

import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.ArrayList;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
class WorkflowDefinitionToWorkflowDefinitionJPAMapper
        implements Function<WorkflowDefinition, WorkflowDefinitionJPA> {

    @Override
    public WorkflowDefinitionJPA apply(WorkflowDefinition definition) {
        var row = new WorkflowDefinitionJPA();
        row.key = new WorkflowDefinitionKey(definition.ref().name(), definition.ref().version());
        row.stages = definition.stages().stream()
                .map(WorkflowDefinitionToWorkflowDefinitionJPAMapper::row)
                .collect(Collectors.toCollection(ArrayList::new));
        return row;
    }

    private static WorkflowStageJPA row(Stage stage) {
        var row = new WorkflowStageJPA();
        row.stageId = stage.id();
        row.agentRole = stage.agentRole();
        if (stage.rework() != null) {
            row.reworkStage = stage.rework().stage();
            row.reworkMaxRounds = stage.rework().maxRounds();
        }
        return row;
    }
}
