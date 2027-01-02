package dev.asf.operations.core.application.openregressionincident;

import dev.asf.operations.core.domain.model.CheckState;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.port.DeploymentCheckRepository;
import dev.asf.operations.core.domain.port.IncidentRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class OpenRegressionIncidentCommandHandler extends DomainCommandHandler<OpenRegressionIncidentCommand> {

    private final IncidentRepository incidents;
    private final DeploymentCheckRepository checks;
    private final Clock clock;

    public OpenRegressionIncidentCommandHandler(
            IncidentRepository incidents, DeploymentCheckRepository checks, Clock clock) {
        this.incidents = incidents;
        this.checks = checks;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(OpenRegressionIncidentCommand command) {
        var id = UUID.nameUUIDFromBytes(("regression:" + command.checkId()).getBytes(StandardCharsets.UTF_8));
        checks.find(command.checkId())
                .filter(check -> check.state() == CheckState.REGRESSED)
                .ifPresent(check -> incidents.add(Incident.ofRegression(
                        id,
                        check.repository(),
                        check.id(),
                        check.signals().stream()
                                .filter(signal -> signal.state() == CheckState.REGRESSED)
                                .map(signal -> "%s: %s before, %s after the deployment of %s"
                                        .formatted(signal.name(), signal.before(), signal.after(), check.commit()))
                                .toList(),
                        clock.instant())));
        return DomainCommandResponse.successResponse(id);
    }
}
