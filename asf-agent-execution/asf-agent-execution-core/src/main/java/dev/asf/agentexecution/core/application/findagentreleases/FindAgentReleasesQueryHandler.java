package dev.asf.agentexecution.core.application.findagentreleases;

import dev.asf.agentexecution.core.ReleaseRecord;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAgentReleasesQueryHandler
        extends DomainQueryHandler<FindAgentReleasesQuery, List<ReleaseRecord>> {

    private final ReleasedVersions releases;

    public FindAgentReleasesQueryHandler(ReleasedVersions releases) {
        this.releases = releases;
    }

    @Override
    public DomainQueryResponse<List<ReleaseRecord>> handle(FindAgentReleasesQuery query) {
        var newestFirst = releases.history(query.role()).reversed().stream()
                .map(release -> new ReleaseRecord(
                        release.version().toString(),
                        release.releasedBy(),
                        release.releasedAt(),
                        release.reason(),
                        release.evaluated()))
                .toList();
        return DomainQueryResponse.sucessResponse(newestFirst);
    }
}
