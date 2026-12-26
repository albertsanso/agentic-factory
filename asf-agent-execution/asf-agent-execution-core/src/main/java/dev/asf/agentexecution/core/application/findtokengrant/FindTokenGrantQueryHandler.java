package dev.asf.agentexecution.core.application.findtokengrant;

import dev.asf.agentexecution.core.ExternalToolOffers;
import dev.asf.agentexecution.core.RunToken;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.TokenGrant;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import java.time.Clock;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindTokenGrantQueryHandler extends DomainQueryHandler<FindTokenGrantQuery, TokenGrant> {

    private final RunRepository repository;
    private final Clock clock;
    private final AgentVersionRepository agents;
    private final StageReports reports;

    private final ExternalToolOffers offers;

    public FindTokenGrantQueryHandler(
            RunRepository repository, AgentVersionRepository agents, StageReports reports, ExternalToolOffers offers,
            Clock clock) {
        this.offers = offers;
        this.reports = reports;
        this.repository = repository;
        this.agents = agents;
        this.clock = clock;
    }

    @Override
    public DomainQueryResponse<TokenGrant> handle(FindTokenGrantQuery query) {
        return repository
                .findByTokenHash(RunToken.hash(query.token()))
                .filter(run -> run.isActive(clock.instant()))
                .map(this::grant)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private TokenGrant grant(Run run) {
        var agent = agents.find(run.task().agentRole(), run.agentVersion())
                .orElseThrow(() -> new IllegalStateException("No published version %s of the agent role '%s'"
                        .formatted(run.agentVersion(), run.task().agentRole())));
        return new TokenGrant(
                run.id(),
                run.attempt(),
                run.task().agentRole(),
                run.task().repository(),
                reports.startRef(run.task()).orElse(null),
                run.workspaceOpened(),
                agent.tools(),
                agent.callLimit(),
                agent.rules(),
                agent.contextTokens(),
                offers.ofRun(agent.tools(), agent.rules(), run.task().repository()));
    }
}
