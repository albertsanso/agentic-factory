package dev.asf.agentexecution.core.application.findtokengrant;

import dev.asf.agentexecution.core.RunToken;
import dev.asf.agentexecution.core.TokenGrant;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import java.time.Clock;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindTokenGrantQueryHandler extends DomainQueryHandler<FindTokenGrantQuery, TokenGrant> {

    private final RunRepository repository;
    private final Clock clock;

    public FindTokenGrantQueryHandler(RunRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public DomainQueryResponse<TokenGrant> handle(FindTokenGrantQuery query) {
        return repository
                .findByTokenHash(RunToken.hash(query.token()))
                .filter(run -> run.isActive(clock.instant()))
                .map(run -> new TokenGrant(
                        run.id(),
                        run.attempt(),
                        run.task().agentRole(),
                        run.task().repository(),
                        repository.changes(run.task().workItemId()).orElse(null),
                        run.workspaceOpened()))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
