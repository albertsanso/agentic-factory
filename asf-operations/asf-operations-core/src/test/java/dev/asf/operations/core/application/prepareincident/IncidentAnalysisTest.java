package dev.asf.operations.core.application.prepareincident;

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
            List.of(new RecentDeployment("abc", NOW.minusSeconds(600), List.of(), List.of()));

    private final ChangeDeliveryApi delivery = fake(ChangeDeliveryApi.class, (name, args) -> deployments);
    private final IncidentWork work = (id, repository, commit, description) -> {
        opened.add(id);
        statuses.put(id, WorkItemStatus.IN_PROGRESS);
        return Optional.empty();
    };
    private final WorkItemApi workItems = fake(WorkItemApi.class, (name, args) -> {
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
        var publish = new PublishIncidentReportCommandHandler(incidents, results);

        var answer = publish.handle(new PublishIncidentReportCommand(incident.analysis().workItem()));

        assertEquals(true, answer.getResponse());
        assertEquals(IncidentState.REPORTED, incident.state());
        assertFalse(incident.analysis().report().conclusive());
        assertEquals(2, incident.analysis().report().candidates().size());
        assertEquals(false, publish.handle(new PublishIncidentReportCommand(UUID.randomUUID())).getResponse());
    }

    @Test
    void anAnalysisThatFailsLeavesTheIncidentOpenAndSaysWhy() {
        var incident = opened();
        var id = new WorkItemId(incident.analysis().workItem());
        statuses.put(id, WorkItemStatus.BLOCKED);

        var shown = IncidentDetails.of(incident, workItems);

        assertEquals("ANALYSING", shown.state());
        assertEquals("no model", shown.withoutReport());
        assertEquals(1, shown.alerts().size());
        assertEquals("abc", shown.deployments().getFirst().commit());
        assertNull(shown.report());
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
