package dev.asf.agentexecution.core.application.findreleasenotes;

import dev.asf.agentexecution.core.ReleaseNotesDetails;
import dev.asf.agentexecution.core.StageReports;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReleaseNotesQueryHandler
        extends DomainQueryHandler<FindReleaseNotesQuery, Optional<ReleaseNotesDetails>> {

    private final StageReports reports;

    public FindReleaseNotesQueryHandler(StageReports reports) {
        this.reports = reports;
    }

    @Override
    public DomainQueryResponse<Optional<ReleaseNotesDetails>> handle(FindReleaseNotesQuery query) {
        return DomainQueryResponse.sucessResponse(reports.releaseNotes(query.draftId()));
    }
}
