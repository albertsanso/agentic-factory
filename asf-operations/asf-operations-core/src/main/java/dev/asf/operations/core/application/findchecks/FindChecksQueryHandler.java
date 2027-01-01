package dev.asf.operations.core.application.findchecks;

import dev.asf.operations.core.CheckDetails;
import dev.asf.operations.core.domain.port.DeploymentCheckRepository;
import dev.asf.operations.core.domain.port.TelemetryTargets;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Repositories of projects that the person has no access to are left out, as if they had no checks. */
public class FindChecksQueryHandler extends DomainQueryHandler<FindChecksQuery, List<CheckDetails>> {

    private static final int LIMIT = 100;

    private final DeploymentCheckRepository checks;
    private final TelemetryTargets targets;
    private final Projects projects;

    public FindChecksQueryHandler(DeploymentCheckRepository checks, TelemetryTargets targets, Projects projects) {
        this.checks = checks;
        this.targets = targets;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<List<CheckDetails>> handle(FindChecksQuery query) {
        var access = projects.accessOf(query.person());
        var visible = targets.repositories().stream()
                .filter(name -> query.repository() == null || name.equals(query.repository()))
                .filter(name -> access.allows(projects.ofRepository(name).key()))
                .toList();
        return DomainQueryResponse.sucessResponse(
                checks.latest(visible, LIMIT).stream().map(CheckDetails::of).toList());
    }
}
