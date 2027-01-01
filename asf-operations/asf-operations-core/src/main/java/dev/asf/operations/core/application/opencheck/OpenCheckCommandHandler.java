package dev.asf.operations.core.application.opencheck;

import dev.asf.operations.core.domain.model.DeploymentCheck;
import dev.asf.operations.core.domain.port.DeploymentCheckRepository;
import dev.asf.operations.core.domain.port.TelemetryTargets;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Only for a repository that names signals, and only for a deployment of the last day: the history that the factory
 * reads at its first look is recorded and not judged.
 */
public class OpenCheckCommandHandler extends DomainCommandHandler<OpenCheckCommand> {

    private static final Duration RECENT = Duration.ofHours(24);

    private final DeploymentCheckRepository checks;
    private final TelemetryTargets targets;
    private final Clock clock;

    public OpenCheckCommandHandler(DeploymentCheckRepository checks, TelemetryTargets targets, Clock clock) {
        this.checks = checks;
        this.targets = targets;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(OpenCheckCommand command) {
        if (targets.find(command.repository()).isPresent()
                && command.deployedAt().isAfter(clock.instant().minus(RECENT))) {
            checks.add(DeploymentCheck.open(
                    command.deploymentId(), command.repository(), command.commit(), command.deployedAt()));
        }
        return DomainCommandResponse.successResponse(command.deploymentId());
    }
}
