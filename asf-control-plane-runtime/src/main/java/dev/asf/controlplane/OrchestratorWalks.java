package dev.asf.controlplane;

import dev.asf.orchestrator.core.application.walkworkflow.WalkWorkflowQuery;
import dev.asf.orchestrator.core.domain.model.WalkDemands;
import dev.asf.orchestrator.core.domain.model.WalkReport;
import dev.asf.projectworkflow.adapter.api.WorkflowsAdapter;
import dev.asf.projectworkflow.core.AgentRoles;
import dev.asf.projectworkflow.core.domain.model.Demands;
import dev.asf.projectworkflow.core.domain.model.Walk;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.port.WorkflowWalks;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Has the orchestrator find the ways through a definition, so that project workflow depends on no orchestrator. */
class OrchestratorWalks implements WorkflowWalks {

    private final QueryBus queries;
    private final AgentRoles roles;

    OrchestratorWalks(QueryBus queries, AgentRoles roles) {
        this.queries = queries;
        this.roles = roles;
    }

    @Override
    public Walk walk(WorkflowDefinition definition, Demands demands) {
        DomainQueryResponse<WalkReport> response = queries.push(new WalkWorkflowQuery(
                WorkflowsAdapter.compiled(definition),
                roles.keeping(),
                new WalkDemands(demands.approvals(), demands.checks(), demands.specification())));
        var report = response.getResponse();
        return new Walk(
                report.violations().stream()
                        .map(found -> new Walk.Violation(
                                Walk.Kind.valueOf(found.kind().name()),
                                found.missing(),
                                found.changedBy(),
                                found.way()))
                        .toList(),
                report.asked().stream()
                        .map(asked -> new Walk.Asked(
                                asked.tier(), asked.stage(), asked.byDefinition(), asked.byDemands()))
                        .toList(),
                report.mostRuns());
    }
}
