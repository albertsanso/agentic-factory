package dev.asf.operations.core.application.prepareincident;

import dev.asf.operations.core.domain.port.RunbookRepository;
import dev.asf.operations.core.domain.model.RunbookAction;
import dev.asf.operations.core.domain.model.Runbook;
import dev.asf.operations.core.domain.event.ActionRequestedEvent;
import dev.asf.operations.core.domain.event.ActionRefusedEvent;
import dev.asf.operations.core.application.proposerollback.ProposeRollbackCommandHandler;
import dev.asf.operations.core.application.proposerollback.ProposeRollbackCommand;
import dev.asf.operations.core.ActionProposals;
import dev.asf.governance.api.GateApi;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.IncidentReport;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.RecentDeployment;
import dev.asf.operations.core.IncidentDetails;
import dev.asf.operations.core.InMemoryIncidents;
import dev.asf.operations.core.application.publishincidentreport.PublishIncidentReportCommand;
import dev.asf.operations.core.application.publishincidentreport.PublishIncidentReportCommandHandler;
import dev.asf.operations.core.domain.model.Alert;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.IncidentWork;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The scenarios of "Alerts are analysed", and the limit of analyses. */
class IncidentAnalysisTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

    private final InMemoryIncidents incidents = new InMemoryIncidents();
    private final List<WorkItemId> opened = new ArrayList<>();
    private final List<CodeChange> imported = new ArrayList<>();
    private final Map<WorkItemId, WorkItemStatus> statuses = new HashMap<>();
    private List<RecentDeployment> deployments =
            List.of(new RecentDeployment("abc", "old", NOW.minusSeconds(600), List.of(), List.of()));

    private final ChangeDeliveryApi delivery = fake(ChangeDeliveryApi.class, (name, args) -> deployments);
    private final IncidentWork work = (id, repository, commit, description) -> {
        opened.add(id);
        statuses.put(id, WorkItemStatus.IN_PROGRESS);
        return Optional.empty();
    };
    private final List<UUID> openedGates = new ArrayList<>();
    private boolean approved;
    private final WorkItemApi workItems = fake(WorkItemApi.class, (name, args) -> {
        if (name.equals("awaitAction")) {
            return Optional.of((RunId) args[1]);
        }
        if (name.equals("block")) {
            statuses.put((WorkItemId) args[0], WorkItemStatus.BLOCKED);
            return null;
        }
        var status = statuses.get((WorkItemId) args[0]);
        return Optional.ofNullable(status).map(state -> view((WorkItemId) args[0], state));
    });
    private final RunApi runs = fake(RunApi.class, (name, args) -> {
        imported.add((CodeChange) args[2]);
        return null;
    });
    private final PrepareIncidentCommandHandler prepare =
            new PrepareIncidentCommandHandler(incidents, delivery, work, workItems, runs, 2);

    private Incident opened() {
        var id = UUID.randomUUID();
        incidents.add(Incident.open(
                id, "shop", new Alert(id.toString(), Map.of(), Map.of(), NOW, null), NOW));
        var incident = incidents.stored.get(id);
        prepare.handle(new PrepareIncidentCommand(id));
        return incident;
    }

    @Test
    void anIncidentIsAnalysedFromTheDeployedCommit() {
        var incident = opened();

        assertEquals(IncidentState.ANALYSING, incident.state());
        assertEquals("abc", imported.getFirst().baseCommit());
        assertEquals(opened.getFirst().value(), incident.analysis().workItem());

        prepare.handle(new PrepareIncidentCommand(incident.id()));
        assertEquals(1, opened.size());
    }

    @Test
    void anUncertainCauseIsReportedWithItsCandidates() {
        var incident = opened();
        var report = new IncidentReport(
                new RunId(UUID.randomUUID()), "Unclear", false,
                List.of(new IncidentReport.Candidate("a", "x"), new IncidentReport.Candidate("b", "y")),
                List.of(), List.of(), "", "");
        var results = fake(StageResults.class, (name, args) -> Optional.of(report));
        var publish = publish(results);

        var answer = publish.handle(published(incident, report.runId()));

        assertEquals(true, answer.getResponse());
        assertEquals(IncidentState.REPORTED, incident.state());
        assertFalse(incident.analysis().report().conclusive());
        assertEquals(2, incident.analysis().report().candidates().size());
        assertEquals(
                false,
                publish.handle(new PublishIncidentReportCommand(UUID.randomUUID(), UUID.randomUUID()))
                        .getResponse());
    }

    @Test
    void anAnalysisThatFailsLeavesTheIncidentOpenAndSaysWhy() {
        var incident = opened();
        var id = new WorkItemId(incident.analysis().workItem());
        statuses.put(id, WorkItemStatus.BLOCKED);

        var shown = IncidentDetails.of(incident, workItems, false);

        assertEquals("ANALYSING", shown.state());
        assertEquals("no model", shown.withoutReport());
        assertEquals(1, shown.alerts().size());
        assertEquals("abc", shown.deployments().getFirst().commit());
        assertNull(shown.report());
        assertTrue(shown.actions().isEmpty());
        // Without a report there is nothing to start a hotfix from.
        assertEquals(List.of("CLOSE"), IncidentDetails.of(incident, workItems, true).actions());
    }

    @Test
    void anAlertStormRecordsFurtherIncidentsWithoutAnalysis() {
        var first = opened();
        opened();
        var third = opened();

        assertEquals(IncidentState.OPEN, third.state());
        assertTrue(third.analysis().note().contains("as many as are allowed"));
        assertEquals(2, opened.size());

        // Blocked work costs nothing more, so it makes room.
        statuses.put(new WorkItemId(first.analysis().workItem()), WorkItemStatus.BLOCKED);
        assertEquals(IncidentState.ANALYSING, opened().state());
    }

    @Test
    void withoutAKnownDeploymentThereIsNoAnalysis() {
        deployments = List.of();

        var incident = opened();

        assertTrue(incident.analysis().note().contains("No deployment"));
        assertTrue(opened.isEmpty());
    }

    @Test
    void anActionStartsOnlyOnceAPersonAgreed() {
        var incident = opened();
        var report = naming("rollback");
        var publish = publish(fake(StageResults.class, (name, args) -> Optional.of(report)));

        publish.handle(published(incident, report.runId()));

        assertEquals(Map.of("commit", "old"), incident.analysis().proposal().inputs());
        assertEquals(List.of(incident.analysis().proposal().gateId()), openedGates);
        assertEquals(IncidentState.REPORTED, incident.state());

        // The event again, before anybody decided.
        publish.handle(published(incident, report.runId()));
        assertFalse(incident.analysis().proposal().requested());

        approved = true;
        publish.handle(published(incident, report.runId()));
        publish.handle(published(incident, report.runId()));

        assertEquals(IncidentState.ACTING, incident.state());
        assertTrue(incident.analysis().proposal().requested());
        assertEquals(
                1,
                incident.getEvents().stream().filter(ActionRequestedEvent.class::isInstance).count());
    }

    @Test
    void anActionThatNoRunbookHasIsRefusedAndRecorded() {
        var incident = opened();
        var report = naming("rm -rf /");

        publish(fake(StageResults.class, (name, args) -> Optional.of(report)))
                .handle(published(incident, report.runId()));

        assertNull(incident.analysis().proposal());
        assertTrue(openedGates.isEmpty());
        assertTrue(incident.getEvents().stream().anyMatch(ActionRefusedEvent.class::isInstance));
    }

    @Test
    void aNewReportAfterRequestedChangesProposesAnew() {
        var incident = opened();
        var first = naming("rollback");
        var second = naming("rollback");
        var latest = new IncidentReport[] {first};
        var publish = publish(fake(StageResults.class, (name, args) -> Optional.of(latest[0])));

        publish.handle(published(incident, first.runId()));
        latest[0] = second;
        publish.handle(published(incident, second.runId()));

        assertEquals(2, openedGates.stream().distinct().count());
    }

    @Test
    void theRollbackOfARegressionIsProposedAlsoIfTheAnalysisIsBlocked() {
        var id = UUID.randomUUID();
        incidents.add(Incident.ofRegression(id, "shop", UUID.randomUUID(), List.of("error-rate: 1 to 9"), NOW));
        prepare.handle(new PrepareIncidentCommand(id));
        var incident = incidents.stored.get(id);
        var workItem = new WorkItemId(incident.analysis().workItem());
        statuses.put(workItem, WorkItemStatus.BLOCKED);
        var propose = new ProposeRollbackCommandHandler(incidents, proposals(), workItems);

        propose.handle(new ProposeRollbackCommand(workItem.value()));

        assertEquals("rollback", incident.analysis().proposal().action());
        assertEquals(1, openedGates.size());
    }

    private IncidentReport naming(String action) {
        return new IncidentReport(
                new RunId(UUID.randomUUID()), "Broken", true, List.of(), List.of(), List.of(), action, "");
    }

    private ActionProposals proposals() {
        var rollback = Runbook.of("shop", "1.0.0", "shop", List.of(new RunbookAction(
                "rollback", RunbookAction.Kind.ROLLBACK, "Go back", "deploy.yml", "main",
                Map.of("commit", "${previousCommit}"))));
        rollback.approve("sam", "read", NOW);
        var runbooks = fake(RunbookRepository.class, (name, args) -> List.of(rollback));
        return new ActionProposals(runbooks, gates(), workItems);
    }

    private GateApi gates() {
        return fake(GateApi.class, (name, args) -> {
            if (name.equals("openAction")) {
                openedGates.add((UUID) args[0]);
                return null;
            }
            return approved;
        });
    }

    private PublishIncidentReportCommandHandler publish(StageResults results) {
        return new PublishIncidentReportCommandHandler(incidents, results, proposals(), gates(), workItems);
    }

    private static PublishIncidentReportCommand published(Incident incident, RunId run) {
        return new PublishIncidentReportCommand(incident.analysis().workItem(), run.value());
    }

    private static WorkItemView view(WorkItemId id, WorkItemStatus status) {
        var components = WorkItemView.class.getRecordComponents();
        var types = new Class<?>[components.length];
        var values = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            values[i] = switch (components[i].getName()) {
                case "id" -> id;
                case "status" -> status;
                case "blockedReason" -> status == WorkItemStatus.BLOCKED ? "no model" : null;
                case "clarifications" -> List.of();
                default -> types[i] == int.class ? 0 : types[i] == boolean.class ? false : null;
            };
        }
        try {
            return WorkItemView.class.getDeclaredConstructor(types).newInstance(values);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private interface Answer {
        Object of(String method, Object[] args);
    }

    private static <T> T fake(Class<T> type, Answer answer) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (_, method, args) -> answer.of(method.getName(), args)));
    }
}
