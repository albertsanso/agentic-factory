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
        row.result = definition.result().text();
        row.feedbackTo = definition.feedbackTo();
        if (definition.iterations() != null) {
            row.iterationsRequired = definition.iterations().required();
            row.scopeApprovers = definition.iterations().scopeApprovers().toArray(String[]::new);
            row.changeApprovers = definition.iterations().changeApprovers().toArray(String[]::new);
            row.scopeSignature = definition.iterations().signature();
        }
        if (definition.release() != null) {
            row.releaseApprovers = definition.release().approvers().toArray(String[]::new);
            row.releaseSignature = definition.release().signature();
            row.releaseAuditPack = definition.release().auditPack();
        }
        row.stages = definition.stages().stream()
                .map(WorkflowDefinitionToWorkflowDefinitionJPAMapper::row)
                .collect(Collectors.toCollection(ArrayList::new));
        for (int position = 0; position < definition.stages().size(); position++) {
            var gate = definition.stages().get(position).gate();
            if (gate == null) {
                continue;
            }
            for (var entry : gate.approvers().entrySet()) {
                var approver = new WorkflowGateApproverJPA();
                approver.position = position;
                approver.role = entry.getKey();
                approver.tier = entry.getValue().level();
                row.approvers.add(approver);
            }
        }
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
        if (stage.gate() != null) {
            row.gateReturnTo = stage.gate().returnTo();
            row.gateSignature = stage.gate().signature();
        }
        if (stage.exit() != null) {
            row.exitChecks = String.join(",", stage.exit().checks());
            row.exitFailOn = stage.exit().failOn();
            row.exitMinCoverage = stage.exit().minCoverage();
        }
        if (stage.tasks() != null) {
            row.tasksMaxParallel = stage.tasks().maxParallel();
        }
        return row;
    }
}
