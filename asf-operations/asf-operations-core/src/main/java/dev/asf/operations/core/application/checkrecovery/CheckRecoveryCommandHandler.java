package dev.asf.operations.core.application.checkrecovery;

import dev.asf.operations.core.Comparison;
import dev.asf.operations.core.TelemetryRefused;
import dev.asf.operations.core.TelemetryUnavailable;
import dev.asf.operations.core.domain.model.ActionExecution.Recovery;
import dev.asf.operations.core.domain.model.ActionExecution.State;
import dev.asf.operations.core.domain.model.CheckState;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.SignalResult;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.operations.core.domain.port.Telemetry;
import dev.asf.operations.core.domain.port.TelemetryTargets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CheckRecoveryCommandHandler extends DomainCommandHandler<CheckRecoveryCommand> {

    private static final Duration PATIENCE = Duration.ofHours(1);

    private final IncidentRepository incidents;
    private final TelemetryTargets targets;
    private final Telemetry telemetry;
    private final Clock clock;

    public CheckRecoveryCommandHandler(
            IncidentRepository incidents, TelemetryTargets targets, Telemetry telemetry, Clock clock) {
        this.incidents = incidents;
        this.targets = targets;
        this.telemetry = telemetry;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(CheckRecoveryCommand command) {
        incidents.acting().forEach(this::check);
        return DomainCommandResponse.successResponse(null);
    }

    private void check(Incident incident) {
        var execution = incident.analysis().execution();
        // Nothing runs after a refusal, and one that is starting is not over yet.
        if (execution == null || execution.recovery() != null || execution.state() == State.STARTING
                || execution.state() == State.FAILED) {
            return;
        }
        var settings = targets.find(incident.repository()).orElse(null);
        var deployments = incident.analysis().deployments();
        if (settings == null || deployments.isEmpty()) {
            decide(incident, Recovery.UNKNOWN, List.of(), settings == null
                    ? "The repository names no signals."
                    : "No deployment before the incident is known.");
            return;
        }
        var from = execution.startedAt().plus(settings.settle());
        var end = from.plus(settings.window());
        var now = clock.instant();
        if (now.isBefore(end)) {
            return;
        }
        var deployed = deployments.getFirst().deployedAt();
        try {
            var results = settings.signals().stream()
                    .map(signal -> Comparison.of(
                            signal,
                            settings.window(),
                            telemetry.samples(signal.query(), deployed.minus(settings.window()), deployed),
                            telemetry.samples(signal.query(), from, end)))
                    .toList();
            var worse = results.stream().anyMatch(result -> result.state() == CheckState.REGRESSED);
            var unknown = results.isEmpty()
                    || results.stream().anyMatch(result -> result.state() == CheckState.UNKNOWN);
            decide(incident, worse ? Recovery.NOT_RECOVERED : unknown ? Recovery.UNKNOWN : Recovery.RECOVERED,
                    results, unknown && !worse ? "There were too few samples." : null);
        } catch (TelemetryRefused e) {
            decide(incident, Recovery.UNKNOWN, List.of(), e.getMessage());
        } catch (TelemetryUnavailable e) {
            if (!now.isBefore(end.plus(PATIENCE))) {
                decide(incident, Recovery.UNKNOWN, List.of(), e.getMessage());
            }
        }
    }

    private void decide(Incident known, Recovery found, List<SignalResult> results, String why) {
        incidents.exclusively(known.repository(), () -> {
            var incident = incidents.find(known.id()).orElseThrow();
            if (incident.analysis().execution().recovery() == null) {
                incident.recoveryChecked(found, results, why);
                // A lost race is taken up again by the next sweep.
                incidents.update(incident);
            }
            return null;
        });
    }
}
