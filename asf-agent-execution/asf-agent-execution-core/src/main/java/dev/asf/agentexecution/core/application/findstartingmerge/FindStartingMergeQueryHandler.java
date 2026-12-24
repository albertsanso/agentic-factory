package dev.asf.agentexecution.core.application.findstartingmerge;

import dev.asf.agentexecution.core.RunToken;
import dev.asf.agentexecution.core.StartingMerge;
import dev.asf.agentexecution.core.TaskChanges;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import java.time.Clock;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindStartingMergeQueryHandler extends DomainQueryHandler<FindStartingMergeQuery, Optional<StartingMerge>> {

    private final RunRepository repository;
    private final TaskChanges changes;
    private final Clock clock;

    public FindStartingMergeQueryHandler(RunRepository repository, TaskChanges changes, Clock clock) {
        this.repository = repository;
        this.changes = changes;
        this.clock = clock;
    }

    @Override
    public DomainQueryResponse<Optional<StartingMerge>> handle(FindStartingMergeQuery query) {
        return repository
                .findByTokenHash(RunToken.hash(query.token()))
                .filter(run -> run.isActive(clock.instant()))
                .filter(run -> run.id().equals(query.runId()) && run.attempt() == query.attempt())
                .map(run -> run.task().start() == null || run.task().start().merge() == null
                        ? Optional.<StartingMerge>empty()
                        : Optional.of(changes.startingMerge(run.task().start().merge())))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
