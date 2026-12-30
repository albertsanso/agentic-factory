package dev.asf.changedelivery.core.application.findreleases;

import dev.asf.changedelivery.core.ReleaseDetails;
import dev.asf.changedelivery.core.ReleaseReader;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReleasesQueryHandler extends DomainQueryHandler<FindReleasesQuery, List<ReleaseDetails>> {

    private final ReleaseRepository releases;
    private final ReleaseReader reader;

    private final Projects projects;

    public FindReleasesQueryHandler(ReleaseRepository releases, ReleaseReader reader, Projects projects) {
        this.projects = projects;
        this.releases = releases;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<List<ReleaseDetails>> handle(FindReleasesQuery query) {
        if (projects.find(query.project()).isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        return DomainQueryResponse.sucessResponse(
                releases.all(query.project()).stream().map(reader::summary).toList());
    }
}
