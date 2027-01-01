package dev.asf.operations.core.application.findregression;

import dev.asf.operations.core.RegressionDetails;
import dev.asf.operations.core.domain.model.CheckState;
import dev.asf.operations.core.domain.port.DeploymentCheckRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRegressionQueryHandler extends DomainQueryHandler<FindRegressionQuery, RegressionDetails> {

    /** The approver role of the people who answer for what runs in production. */
    private static final String ON_CALL = "on-call";

    private final DeploymentCheckRepository checks;
    private final Projects projects;

    public FindRegressionQueryHandler(DeploymentCheckRepository checks, Projects projects) {
        this.checks = checks;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<RegressionDetails> handle(FindRegressionQuery query) {
        var check = checks.find(query.checkId())
                .filter(found -> found.state() == CheckState.REGRESSED)
                .orElse(null);
        if (check == null) {
            return DomainQueryResponse.failResponse(null);
        }
        var project = projects.ofRepository(check.repository()).key();
        return DomainQueryResponse.sucessResponse(new RegressionDetails(
                check.repository(),
                project,
                check.commit(),
                check.deployedAt(),
                check.signals().stream()
                        .filter(signal -> signal.state() == CheckState.REGRESSED)
                        .map(signal -> "%s: %s before, %s after"
                                .formatted(signal.name(), signal.before(), signal.after()))
                        .toList(),
                query.users().stream()
                        .filter(user -> projects.approverRolesOf(user, project).contains(ON_CALL))
                        .collect(Collectors.toSet())));
    }
}
