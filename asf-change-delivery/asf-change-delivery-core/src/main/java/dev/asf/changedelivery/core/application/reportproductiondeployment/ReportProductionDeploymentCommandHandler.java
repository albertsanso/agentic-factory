package dev.asf.changedelivery.core.application.reportproductiondeployment;

import dev.asf.changedelivery.core.DeploymentReport;
import dev.asf.changedelivery.core.Deployments;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.projectworkflow.api.Projects;
import java.time.Clock;
import java.util.regex.Pattern;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** A repository of a project that the person has no access to is answered like an unknown one. */
public class ReportProductionDeploymentCommandHandler
        extends DomainCommandHandler<ReportProductionDeploymentCommand> {

    private static final Pattern COMMIT = Pattern.compile("[0-9a-f]{40}");

    private final ReleaseRepository releases;
    private final DeploymentRepository deployments;
    private final DeliveryTargets targets;
    private final Projects projects;
    private final Clock clock;

    public ReportProductionDeploymentCommandHandler(
            ReleaseRepository releases,
            DeploymentRepository deployments,
            DeliveryTargets targets,
            Projects projects,
            Clock clock) {
        this.releases = releases;
        this.deployments = deployments;
        this.targets = targets;
        this.projects = projects;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ReportProductionDeploymentCommand command) {
        var repository = command.repository();
        var target = repository == null ? null : targets.find(repository).orElse(null);
        if (target == null
                || !projects.accessOf(command.person()).allows(projects.ofRepository(repository).key())) {
            throw new ReleaseRefusedException(
                    ReleaseRefusedException.Reason.NOT_FOUND, "There is no repository that delivers with this name");
        }
        if (target.production() == null) {
            throw ReleaseRefusedException.invalid("The repository names no production environment");
        }
        if (command.environment() != null && !command.environment().equals(target.production())) {
            throw ReleaseRefusedException.invalid(
                    "Only deployments to '%s' are recorded without a release".formatted(target.production()));
        }
        if (command.commit() == null || !COMMIT.matcher(command.commit()).matches()) {
            throw ReleaseRefusedException.invalid("A deployment names its commit by its full ID");
        }
        DeploymentReport.check(command.deployedAt(), command.url(), clock);
        var release = releases.holding(repository).stream()
                .filter(found -> found.state().signed() && found.ranges().stream()
                        .anyMatch(range -> range.repository().equals(repository)
                                && command.commit().equals(range.head())
                                && !range.nothingNew()))
                .findFirst()
                .orElse(null);
        new Deployments(deployments, targets).record(release, release == null
                ? Deployment.unclaimed(
                        repository, command.commit(), target.production(), command.deployedAt(), command.url(), null,
                        command.person())
                : Deployment.of(
                        release, repository, target.production(), command.deployedAt(), command.url(), null,
                        command.person()));
        return DomainCommandResponse.successResponse(repository);
    }
}
