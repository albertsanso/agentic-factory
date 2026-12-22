package dev.asf.projectworkflow.adapter.api;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.projectworkflow.core.application.findcurrentworkflow.FindCurrentWorkflowQuery;
import dev.asf.projectworkflow.core.application.findworkflow.FindWorkflowQuery;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.util.Optional;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link Workflows} to other contexts in the same process. */
public class WorkflowsAdapter implements Workflows {

    private final QueryBus queries;

    public WorkflowsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public CompiledWorkflow current() {
        DomainQueryResponse<WorkflowDefinition> response =
                queries.push(new FindCurrentWorkflowQuery(WorkflowResult.CHANGE));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The current workflow is not published");
        }
        return compiled(response.getResponse());
    }

    @Override
    public Optional<CompiledWorkflow> currentReview() {
        DomainQueryResponse<WorkflowDefinition> response =
                queries.push(new FindCurrentWorkflowQuery(WorkflowResult.REVIEW));
        return response.isSuccess() ? Optional.of(compiled(response.getResponse())) : Optional.empty();
    }

    @Override
    public Optional<CompiledWorkflow> find(WorkflowRef ref) {
        DomainQueryResponse<WorkflowDefinition> response = queries.push(new FindWorkflowQuery(ref));
        return response.isSuccess() ? Optional.of(compiled(response.getResponse())) : Optional.empty();
    }

    private static CompiledWorkflow compiled(WorkflowDefinition definition) {
        return new CompiledWorkflow(
                definition.ref().name(),
                definition.ref().version(),
                definition.stages().stream()
                        .map(stage -> new CompiledWorkflow.Stage(
                                stage.id(),
                                stage.agentRole(),
                                stage.rework() == null
                                        ? null
                                        : new CompiledWorkflow.Rework(
                                                stage.rework().stage(),
                                                stage.rework().maxRounds()),
                                stage.gate() == null
                                        ? null
                                        : new CompiledWorkflow.Gate(
                                                stage.gate().returnTo(),
                                                stage.gate().approvers()),
                                stage.exit() == null
                                        ? null
                                        : new CompiledWorkflow.Exit(
                                                stage.exit().checks().stream()
                                                        .map(check -> QualityCheck.of(check).orElseThrow())
                                                        .collect(Collectors.toUnmodifiableSet()),
                                                Severity.of(stage.exit().failOn()).orElseThrow(),
                                                stage.exit().minCoverage())))
                        .toList(),
                CompiledWorkflow.Result.valueOf(definition.result().name()));
    }
}
