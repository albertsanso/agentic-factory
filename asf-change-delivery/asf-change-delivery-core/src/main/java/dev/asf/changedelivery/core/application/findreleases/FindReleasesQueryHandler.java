package dev.asf.changedelivery.core.application.findreleases;

import dev.asf.changedelivery.core.ReleaseList;
import dev.asf.changedelivery.core.ReleaseReader;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReleasesQueryHandler extends DomainQueryHandler<FindReleasesQuery, ReleaseList> {

    private final ReleaseRepository releases;
    private final ReleaseReader reader;

    private final Projects projects;

    private final Workflows workflows;

    public FindReleasesQueryHandler(
            ReleaseRepository releases, ReleaseReader reader, Projects projects, Workflows workflows) {
        this.workflows = workflows;
        this.projects = projects;
        this.releases = releases;
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<ReleaseList> handle(FindReleasesQuery query) {
        var project = projects.find(query.project()).orElse(null);
        if (project == null) {
            return DomainQueryResponse.failResponse(null);
        }
        var releasing = workflows.find(project.workflow())
                .map(workflow -> workflow.release() != null)
                .orElse(false);
        return DomainQueryResponse.sucessResponse(new ReleaseList(
                releasing, releases.all(query.project()).stream().map(reader::summary).toList()));
    }
}
