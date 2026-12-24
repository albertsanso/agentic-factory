package dev.asf.agentexecution.core.application.findstartingchange;

import dev.asf.agentexecution.core.RunToken;
import dev.asf.agentexecution.core.StageReports;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import java.time.Clock;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Serves a change set only to the holder of the token of the attempt, so no other attempt's can be asked for. */
public class FindStartingChangeQueryHandler
        extends DomainQueryHandler<FindStartingChangeQuery, Optional<RunChanges>> {

    private final RunRepository repository;
    private final StageReports reports;
    private final Clock clock;

    public FindStartingChangeQueryHandler(RunRepository repository, StageReports reports, Clock clock) {
        this.repository = repository;
        this.reports = reports;
        this.clock = clock;
    }

    @Override
    public DomainQueryResponse<Optional<RunChanges>> handle(FindStartingChangeQuery query) {
        return repository
                .findByTokenHash(RunToken.hash(query.token()))
                .filter(run -> run.isActive(clock.instant()))
                .filter(run -> run.id().equals(query.runId()) && run.attempt() == query.attempt())
                .map(run -> run.task().start() == null
                        ? reports.changes(run.task().workItemId())
                        : Optional.of(reports.changes(run.task().start())))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
