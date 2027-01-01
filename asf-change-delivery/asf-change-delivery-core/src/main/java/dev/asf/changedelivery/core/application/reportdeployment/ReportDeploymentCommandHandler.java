package dev.asf.changedelivery.core.application.reportdeployment;

import dev.asf.changedelivery.core.DeploymentReport;
import dev.asf.changedelivery.core.Deployments;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Also of a release that is not signed: the factory cannot prevent a deployment, only show it. */
public class ReportDeploymentCommandHandler extends DomainCommandHandler<ReportDeploymentCommand> {

    private final ReleaseRepository releases;
    private final DeploymentRepository deployments;
    private final DeliveryTargets targets;
    private final Clock clock;

    public ReportDeploymentCommandHandler(
            ReleaseRepository releases, DeploymentRepository deployments, DeliveryTargets targets, Clock clock) {
        this.releases = releases;
        this.deployments = deployments;
        this.targets = targets;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ReportDeploymentCommand command) {
        var release = releases.find(command.project(), command.number())
                .orElseThrow(() -> new ReleaseRefusedException(
                        ReleaseRefusedException.Reason.NOT_FOUND, "There is no release " + command.number()));
        if (release.state() == ReleaseState.CANCELLED) {
            throw ReleaseRefusedException.conflict("This release was cancelled");
        }
        var environment = command.environment() == null ? "" : command.environment().strip();
        if (environment.isEmpty() || environment.length() > 100) {
            throw ReleaseRefusedException.invalid("A deployment names its environment");
        }
        DeploymentReport.check(command.deployedAt(), command.url(), clock);
        var holds = release.ranges().stream().anyMatch(range -> range.repository().equals(command.repository())
                && range.head() != null
                && !range.nothingNew());
        if (!holds) {
            throw ReleaseRefusedException.invalid(
                    "The release holds nothing of the repository '%s'".formatted(command.repository()));
        }
        new Deployments(deployments, targets).record(release, Deployment.of(
                release, command.repository(), environment, command.deployedAt(), command.url(), null,
                command.person()));
        return DomainCommandResponse.successResponse(release.number());
    }
}
