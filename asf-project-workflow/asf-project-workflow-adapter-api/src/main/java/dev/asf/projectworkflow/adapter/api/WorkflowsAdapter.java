package dev.asf.projectworkflow.adapter.api;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.projectworkflow.core.application.findautomaticmergefit.FindAutomaticMergeFitQuery;
import dev.asf.projectworkflow.core.application.findcurrentworkflow.FindCurrentWorkflowQuery;
import dev.asf.projectworkflow.core.application.findworkflow.FindWorkflowQuery;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.List;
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
        return current(WorkKind.INTENT)
                .orElseThrow(() -> new IllegalStateException("The current workflow is not published"));
    }

    @Override
    public Optional<CompiledWorkflow> current(WorkKind kind) {
        DomainQueryResponse<WorkflowDefinition> response = queries.push(new FindCurrentWorkflowQuery(
                dev.asf.projectworkflow.core.domain.model.WorkKind.valueOf(kind.name())));
        return response.isSuccess() ? Optional.of(compiled(response.getResponse())) : Optional.empty();
    }

    @Override
    public Optional<CompiledWorkflow> find(WorkflowRef ref) {
        DomainQueryResponse<WorkflowDefinition> response = queries.push(new FindWorkflowQuery(ref));
        return response.isSuccess() ? Optional.of(compiled(response.getResponse())) : Optional.empty();
    }

    @Override
    public List<String> automaticMerge(WorkflowRef ref, int tier) {
        DomainQueryResponse<List<String>> response = queries.push(new FindAutomaticMergeFitQuery(ref, tier));
        return response.getResponse();
    }

    /** The definition as the orchestrator interprets it. */
    public static CompiledWorkflow compiled(WorkflowDefinition definition) {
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
                                                stage.gate().approvers(),
                                                stage.gate().signature()),
                                stage.exit() == null
                                        ? null
                                        : new CompiledWorkflow.Exit(
                                                stage.exit().checks().stream()
                                                        .map(check -> QualityCheck.of(check).orElseThrow())
                                                        .collect(Collectors.toUnmodifiableSet()),
                                                Severity.of(stage.exit().failOn()).orElseThrow(),
                                                stage.exit().minCoverage()),
                                stage.tasks() == null
                                        ? null
                                        : new CompiledWorkflow.Tasks(stage.tasks().maxParallel())))
                        .toList(),
                CompiledWorkflow.Result.valueOf(definition.result().name()),
                definition.feedbackTo(),
                definition.iterations() == null
                        ? null
                        : new CompiledWorkflow.Iterations(
                                definition.iterations().required(),
                                definition.iterations().scopeApprovers(),
                                definition.iterations().changeApprovers(),
                                definition.iterations().signature()),
                definition.release() == null
                        ? null
                        : new CompiledWorkflow.Release(
                                definition.release().approvers(),
                                definition.release().signature(),
                                definition.release().auditPack()));
    }
}
