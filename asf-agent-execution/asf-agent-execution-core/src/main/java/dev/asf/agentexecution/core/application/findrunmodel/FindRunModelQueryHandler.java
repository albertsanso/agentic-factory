package dev.asf.agentexecution.core.application.findrunmodel;

import dev.asf.agentexecution.core.RunModel;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRunModelQueryHandler extends DomainQueryHandler<FindRunModelQuery, RunModel> {

    private final RunRepository runs;
    private final AgentVersionRepository agents;

    public FindRunModelQueryHandler(RunRepository runs, AgentVersionRepository agents) {
        this.runs = runs;
        this.agents = agents;
    }

    @Override
    public DomainQueryResponse<RunModel> handle(FindRunModelQuery query) {
        return runs.find(query.runId())
                .flatMap(run -> agents.find(run.task().agentRole(), run.agentVersion()))
                .map(agent -> new RunModel(agent.model(), agent.effort()))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
