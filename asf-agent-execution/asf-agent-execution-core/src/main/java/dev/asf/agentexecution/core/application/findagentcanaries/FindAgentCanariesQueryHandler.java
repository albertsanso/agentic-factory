package dev.asf.agentexecution.core.application.findagentcanaries;

import dev.asf.agentexecution.core.CanaryRecord;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAgentCanariesQueryHandler extends DomainQueryHandler<FindAgentCanariesQuery, List<CanaryRecord>> {

    private final AgentCanaries canaries;

    public FindAgentCanariesQueryHandler(AgentCanaries canaries) {
        this.canaries = canaries;
    }

    @Override
    public DomainQueryResponse<List<CanaryRecord>> handle(FindAgentCanariesQuery query) {
        return DomainQueryResponse.sucessResponse(
                canaries.history(query.role()).stream().map(this::describe).toList());
    }

    private CanaryRecord describe(AgentCanary canary) {
        var figures = canary.figures() == null ? canaries.figures(canary.id()) : canary.figures();
        var rules = canary.rules();
        return new CanaryRecord(
                canary.id(),
                canary.version().toString(),
                canary.repositories(),
                canary.status().name(),
                new CanaryRecord.Limits(
                        rules.minWorkItems(), rules.maxBlocked(), rules.maxFailedRuns(), canary.limitUsd()),
                new CanaryRecord.Figures(
                        figures.workItems(),
                        figures.blockedWorkItems(),
                        figures.runs(),
                        figures.failedRuns(),
                        figures.averageCostUsd()),
                canary.startedBy(),
                canary.startedAt(),
                canary.reason(),
                canary.evaluated(),
                canary.exceeded() == null ? null : canary.exceeded().name(),
                canary.endedBy(),
                canary.endedAt(),
                canary.endReason());
    }
}
