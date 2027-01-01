package dev.asf.operations.core.application.evaluatecheck;

import dev.asf.operations.core.Comparison;
import dev.asf.operations.core.TelemetryRefused;
import dev.asf.operations.core.TelemetryUnavailable;
import dev.asf.operations.core.domain.model.CheckState;
import dev.asf.operations.core.domain.model.DeploymentCheck;
import dev.asf.operations.core.domain.model.TelemetrySettings;
import dev.asf.operations.core.domain.port.DeploymentCheckRepository;
import dev.asf.operations.core.domain.port.Telemetry;
import dev.asf.operations.core.domain.port.TelemetryTargets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * A server that cannot be asked is tried again for an hour after the check was due, and then the check is unknown.
 */
public class EvaluateCheckCommandHandler extends DomainCommandHandler<EvaluateCheckCommand> {

    private static final Duration PATIENCE = Duration.ofHours(1);

    private final DeploymentCheckRepository checks;
    private final TelemetryTargets targets;
    private final Telemetry telemetry;
    private final Clock clock;

    public EvaluateCheckCommandHandler(
            DeploymentCheckRepository checks, TelemetryTargets targets, Telemetry telemetry, Clock clock) {
        this.checks = checks;
        this.targets = targets;
        this.telemetry = telemetry;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(EvaluateCheckCommand command) {
        checks.find(command.checkId())
                .filter(check -> check.state() == CheckState.PENDING)
                .ifPresent(this::evaluate);
        return DomainCommandResponse.successResponse(command.checkId());
    }

    private void evaluate(DeploymentCheck check) {
        var now = clock.instant();
        var settings = targets.find(check.repository()).orElse(null);
        if (settings == null) {
            check.unknown("The repository no longer names signals", now);
            checks.decide(check);
            return;
        }
        var end = check.deployedAt().plus(settings.settle()).plus(settings.window());
        if (now.isBefore(end)) {
            return;
        }
        if (checks.deployedBetween(check.repository(), check.deployedAt(), end)) {
            check.superseded(now);
        } else if (!compare(check, settings, end, now)) {
            return;
        }
        checks.decide(check);
    }

    /** False if it is to be tried again. */
    private boolean compare(DeploymentCheck check, TelemetrySettings settings, Instant end, Instant now) {
        var deployed = check.deployedAt();
        try {
            check.compared(settings.signals().stream()
                    .map(signal -> Comparison.of(
                            signal,
                            settings.window(),
                            telemetry.samples(signal.query(), deployed.minus(settings.window()), deployed),
                            telemetry.samples(signal.query(), deployed.plus(settings.settle()), end)))
                    .toList(), now);
        } catch (TelemetryRefused e) {
            check.unknown(e.getMessage(), now);
        } catch (TelemetryUnavailable e) {
            if (now.isBefore(end.plus(PATIENCE))) {
                return false;
            }
            check.unknown(e.getMessage(), now);
        }
        return true;
    }
}
