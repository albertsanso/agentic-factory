package dev.asf.operations.core.application.startaction;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.operations.core.InMemoryIncidents;
import dev.asf.operations.core.WorkflowOutcomeUnknown;
import dev.asf.operations.core.WorkflowRefused;
import dev.asf.operations.core.application.checkrecovery.CheckRecoveryCommand;
import dev.asf.operations.core.application.checkrecovery.CheckRecoveryCommandHandler;
import dev.asf.operations.core.domain.model.ActionExecution.Recovery;
import dev.asf.operations.core.domain.model.ActionExecution.State;
import dev.asf.operations.core.domain.model.Alert;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.operations.core.domain.model.Proposal;
import dev.asf.operations.core.domain.model.RecentChange;
import dev.asf.operations.core.domain.model.Report;
import dev.asf.operations.core.domain.model.Signal;
import dev.asf.operations.core.domain.model.TelemetrySettings;
import dev.asf.operations.core.domain.model.Worse;
import dev.asf.operations.core.domain.port.ProductionWorkflows;
import dev.asf.operations.core.domain.port.TelemetryTargets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** "An action runs once" and "Recovery is checked". */
class ActionStartTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final InMemoryIncidents incidents = new InMemoryIncidents();
    private int sent;
    private RuntimeException answer;
    private final ProductionWorkflows workflows = repository -> (workflow, ref, inputs) -> {
        sent++;
        if (answer != null) {
            throw answer;
        }
    };
    private final StartActionCommandHandler start =
            new StartActionCommandHandler(incidents, workflows, Clock.fixed(NOW, ZoneOffset.UTC));

    private Incident agreed() {
        var id = UUID.randomUUID();
        var incident = Incident.open(id, "shop", new Alert("f", Map.of(), Map.of(), NOW, null), NOW);
        incident.deployed(List.of(new RecentChange("abc", "old", NOW.minusSeconds(600), List.of(), List.of())));
        incident.analysing(UUID.randomUUID());
        incident.reported(new Report("x", true, List.of(), List.of(), List.of(), "rollback", ""), UUID.randomUUID());
        incident.propose(new Proposal(
                UUID.randomUUID(), UUID.randomUUID(), "shop", "1.0.0", "rollback", "Go back", "deploy.yml", "main",
                Map.of(), "digest", false));
        incident.actionAgreed();
        incidents.add(incident);
        return incident;
    }

    @Test
    void anActionRunsOnceHoweverOftenItIsAskedFor() {
        var incident = agreed();

        start.handle(new StartActionCommand(incident.id()));
        start.handle(new StartActionCommand(incident.id()));

        assertEquals(1, sent);
        assertEquals(State.STARTED, incident.analysis().execution().state());
    }

    @Test
    void aLostAnswerIsUnknownAndNotAskedAgain() {
        var incident = agreed();
        answer = new WorkflowOutcomeUnknown("no answer", null);

        start.handle(new StartActionCommand(incident.id()));
        start.handle(new StartActionCommand(incident.id()));

        assertEquals(1, sent);
        assertEquals(State.UNKNOWN, incident.analysis().execution().state());
    }

    @Test
    void aStopWhileStartingIsUnknown() {
        var incident = agreed();
        incident.actionStarting(NOW);

        start.handle(new StartActionCommand(incident.id()));

        assertEquals(0, sent);
        assertEquals(State.UNKNOWN, incident.analysis().execution().state());
    }

    @Test
    void aRefusalIsAFailure() {
        var incident = agreed();
        answer = new WorkflowRefused("no such workflow");

        start.handle(new StartActionCommand(incident.id()));

        assertEquals(State.FAILED, incident.analysis().execution().state());
    }

    @Test
    void theSignalsAfterwardsSayWhetherItRecovered() {
        assertEquals(Recovery.RECOVERED, recovery(1.0));
        assertEquals(Recovery.NOT_RECOVERED, recovery(9.0));
    }

    private Recovery recovery(double after) {
        var incident = agreed();
        start.handle(new StartActionCommand(incident.id()));
        var settings = new TelemetrySettings(
                Duration.ofMinutes(10), Duration.ofMinutes(1),
                List.of(new Signal("errors", "q", Worse.HIGHER, 0.5, 0)));
        TelemetryTargets targets = new TelemetryTargets() {
            @Override
            public Optional<TelemetrySettings> find(String repository) {
                return Optional.of(settings);
            }

            @Override
            public Set<String> repositories() {
                return Set.of("shop");
            }
        };
        // Samples before the deployment are 1, those after the action are the given value.
        var check = new CheckRecoveryCommandHandler(
                incidents,
                targets,
                (query, from, to) -> Collections.nCopies(10, from.isBefore(NOW) ? 1.0 : after),
                Clock.fixed(NOW.plusSeconds(3600), ZoneOffset.UTC));

        check.handle(new CheckRecoveryCommand());

        assertEquals(IncidentState.ACTING, incident.state());
        return incident.analysis().execution().recovery();
    }
}
