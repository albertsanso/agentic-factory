package dev.asf.agentexecution.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.StageReport;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What is read when some runs worked on tasks of a plan. */
class StageReportsTest {

    private static final WorkItemId ITEM = new WorkItemId(new UUID(0, 1));

    private final FakeArtifacts artifacts = new FakeArtifacts();
    private final StageReports reports = new StageReports(artifacts);

    private void report(String stage) {
        artifacts.store(new NewArtifact(
                UUID.randomUUID(), ITEM, stage, "report", "1.0.0", null, 1, Map.of("agentRole", "coder"),
                "{\"output\":\"of %s\"}".formatted(stage).getBytes()));
    }

    private void change(RunId run, int attempt) {
        artifacts.store(new NewArtifact(
                UUID.randomUUID(), ITEM, "implement", "change-set", "2.0.0", run, attempt,
                Map.of("baseCommit", "abc", "threeWay", "false"), run.toString().getBytes()));
    }

    private static List<String> stages(List<StageReport> reports) {
        return reports.stream().map(StageReport::stage).toList();
    }

    @Test
    void aTaskGetsNoReportOfAnotherOneAndLaterStagesGetOneForEach() {
        report("prepare");
        report("implement/T1");
        report("implement/T2");
        report("implement/T1");

        assertEquals(
                List.of("prepare", "implement/T1", "implement/T1"),
                stages(reports.history(new RunTask(ITEM, "implement", "coder", "demo", "", "T1", null))));
        assertEquals(
                4, reports.history(new RunTask(ITEM, "test", "tester", "demo", "")).size());
        assertEquals(List.of("prepare", "implement/T2", "implement/T1"), stages(reports.reports(ITEM)));
    }

    @Test
    void theMergesOfTasksAreOneRoundOfTheirStage() {
        var task = new RunId(new UUID(0, 5));
        var coder = new RunId(new UUID(0, 6));
        change(task, 0);
        change(task, 0);

        // The stage waited for all tasks under an ID that no run has.
        assertTrue(reports.previousChanges(ITEM, "implement", new RunId(new UUID(0, 9))).isEmpty());

        change(coder, 1);
        var previous = reports.previousChanges(ITEM, "implement", coder).orElseThrow();
        assertEquals(task.toString(), new String(previous.patch().bytes()));
    }
}
