package dev.asf.projectworkflow.persistence.workflowdefinition;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Exit;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.IterationRules;
import dev.asf.projectworkflow.core.domain.model.ReleaseRules;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.Tasks;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.util.function.Function;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

@Component
class WorkflowDefinitionJPAToWorkflowDefinitionMapper
        implements Function<WorkflowDefinitionJPA, WorkflowDefinition> {

    @Override
    public WorkflowDefinition apply(WorkflowDefinitionJPA row) {
        return new WorkflowDefinition(
                new WorkflowRef(row.key.name(), row.key.version()),
                IntStream.range(0, row.stages.size())
                        .mapToObj(position -> stage(row, position))
                        .toList(),
                WorkflowResult.of(row.result).orElseThrow(),
                row.feedbackTo,
                row.iterationsRequired == null
                        ? null
                        : new IterationRules(
                                row.iterationsRequired,
                                List.of(row.scopeApprovers),
                                List.of(row.changeApprovers),
                                Boolean.TRUE.equals(row.scopeSignature)),
                row.releaseApprovers == null
                        ? null
                        : new ReleaseRules(
                                List.of(row.releaseApprovers),
                                Boolean.TRUE.equals(row.releaseSignature),
                                Boolean.TRUE.equals(row.releaseAuditPack)));
    }

    private static Stage stage(WorkflowDefinitionJPA row, int position) {
        var stage = row.stages.get(position);
        return new Stage(
                stage.stageId,
                stage.agentRole,
                stage.reworkStage == null ? null : new Rework(stage.reworkStage, stage.reworkMaxRounds),
                stage.gateReturnTo == null
                        ? null
                        : new Gate(
                                stage.gateReturnTo,
                                row.approvers.stream()
                                        .filter(approver -> approver.position == position)
                                        .collect(Collectors.toMap(
                                                approver -> approver.role,
                                                approver -> new RiskTier(approver.tier))),
                                Boolean.TRUE.equals(stage.gateSignature)),
                stage.exitFailOn == null
                        ? null
                        : new Exit(
                                stage.exitChecks.isEmpty() ? List.of() : List.of(stage.exitChecks.split(",")),
                                stage.exitFailOn,
                                stage.exitMinCoverage),
                stage.tasksMaxParallel == null ? null : new Tasks(stage.tasksMaxParallel));
    }
}
