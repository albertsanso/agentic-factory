package dev.asf.agentexecution.core;

import static dev.asf.agentexecution.core.CriteriaCoverage.State.COVERED;
import static dev.asf.agentexecution.core.CriteriaCoverage.State.NOT_COVERED;
import static dev.asf.agentexecution.core.CriteriaCoverage.State.NOT_REPORTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.workmanagement.api.BriefView;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.agentexecution.core.CriteriaCoverage.Entry;
import dev.asf.agentexecution.core.application.findrunhistory.FindRunHistoryQuery;
import dev.asf.agentexecution.core.application.findrunhistory.FindRunHistoryQueryHandler;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.knowledge.api.NewArtifact;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SpecificationsTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 9));

    private final FakeArtifacts artifacts = new FakeArtifacts();
    private final FakeAgents agents = new FakeAgents();
    private final Specifications specifications = new Specifications(artifacts, agents, workItems());

    private int runs;

    /** The brief that the work item starts from, or null. */
    private BriefView brief;

    private WorkItemApi workItems() {
        return (WorkItemApi) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {WorkItemApi.class},
                (_, _, _) -> java.util.Optional.ofNullable(brief));
    }

    @Test
    void theBriefIsTheFirstVersionWithNeitherRunNorStageAndATesterReportsOnIt() {
        brief = new BriefView(
                UUID.randomUUID(), true, "Update log4j", "Move to 2.25", List.of(new BriefView.Criterion("C1", "Updated")),
                "digest", "ops", Instant.EPOCH);
        report("tester", "4.0.0", "\"defectsFound\":false," + criteria("C1", true));

        var versions = specifications.of(WORK_ITEM);

        var first = versions.getFirst();
        assertEquals(1, versions.size());
        assertEquals(null, first.runId());
        assertEquals(null, first.stage());
        assertEquals("digest", first.sha256());
        assertEquals("Update log4j\n\nMove to 2.25", first.content().summary());
        assertEquals("tester", first.coverage().agentRole());

        // What an agent writes after the work returned to the specification follows the brief.
        var second = specification("another", "C1");
        assertEquals(
                java.util.Arrays.asList((RunId) null, second),
                specifications.of(WORK_ITEM).stream().map(SpecificationDetails::runId).toList());
    }

    @Test
    void theBriefOfWorkThatNeedsASpecificationOfItsOwnIsNoVersion() {
        brief = new BriefView(
                UUID.randomUUID(), false, "t", "i", List.of(), "digest", "ops", Instant.EPOCH);

        assertEquals(List.of(), specifications.of(WORK_ITEM));
    }

    @Test
    void hasNoneWithoutTheStage() {
        report("coder", "1.0.0", "\"defectsFound\":false");

        assertEquals(List.of(), specifications.of(WORK_ITEM));
    }

    @Test
    void numbersTheVersionsInOrderAndKeepsTheEarlierOnes() {
        var first = specification("one", "AC-1");
        var second = specification("two", "AC-1", "AC-2");

        var versions = specifications.of(WORK_ITEM);

        assertEquals(List.of(1, 2), versions.stream().map(SpecificationDetails::number).toList());
        assertEquals(List.of(first, second), versions.stream().map(SpecificationDetails::runId).toList());
        assertEquals(List.of("one", "two"), versions.stream().map(v -> v.content().summary()).toList());
        assertEquals("specify", versions.getFirst().stage());
        assertEquals("analyst", versions.getFirst().agentRole());
        assertEquals(List.of("in euros"), versions.getFirst().content().assumptions());
    }

    @Test
    void namesEachVersionWithItsRunInTheHistory() {
        var first = specification("one", "AC-1");
        var second = specification("two", "AC-1");
        var history = new FindRunHistoryQueryHandler(
                _ -> List.of(run(first), run(second)), artifacts);

        var response = history.handle(new FindRunHistoryQuery(WORK_ITEM)).getResponse();

        assertEquals(
                List.of(first, second),
                response.runs().stream().map(RunHistoryReport.Run::runId).toList());
        for (var run : response.runs()) {
            assertEquals(
                    List.of("specification"), run.artifacts().stream().map(RunHistoryReport.Artifact::type).toList());
        }
    }

    @Test
    void saysWhichTestsCoverEachCriterion() {
        specification("one", "AC-1", "AC-2", "AC-3", "AC-4");
        report("coder", "1.0.0", "\"defectsFound\":false");
        report("tester", "4.0.0", """
                "defectsFound":false,"criteria":[
                 {"id":"AC-2","covered":false,"tests":[],"reason":"no fixture"},
                 {"id":"AC-1","covered":true,"tests":["RoundingTest"],"reason":""},
                 {"id":"AC-3","covered":true,"tests":[],"reason":""},
                 {"id":"AC-9","covered":true,"tests":["OtherTest"],"reason":""}]""");

        var coverage = specifications.of(WORK_ITEM).getFirst().coverage();

        assertEquals("tester", coverage.agentRole());
        assertEquals(
                List.of(
                        new Entry("AC-1", COVERED, List.of("RoundingTest"), ""),
                        new Entry("AC-2", NOT_COVERED, List.of(), "no fixture"),
                        // Without a test that shows it, the claim holds nothing.
                        new Entry("AC-3", NOT_COVERED, List.of(), ""),
                        new Entry("AC-4", NOT_REPORTED, List.of(), "")),
                coverage.criteria());
    }

    @Test
    void countsTheWorseOfTwoClaimsAndTheLatestReport() {
        specification("one", "AC-1", "AC-2");
        report("tester", "4.0.0", criteria("AC-1", true));
        report("tester", "4.0.0", criteria("AC-1", true) + ",\"ignored\":0");
        report("tester", "4.0.0", """
                "criteria":[{"id":"AC-1","covered":true,"tests":["A"],"reason":""},
                 {"id":"AC-1","covered":false,"tests":[],"reason":"flaky"},
                 {"id":"AC-2","covered":false,"tests":[],"reason":"later"},
                 {"id":"AC-2","covered":true,"tests":["B"],"reason":""}]""");

        assertEquals(
                List.of(
                        new Entry("AC-1", NOT_COVERED, List.of(), "flaky"),
                        new Entry("AC-2", NOT_COVERED, List.of(), "later")),
                specifications.of(WORK_ITEM).getFirst().coverage().criteria());
    }

    @Test
    void isNotTestedUntilTheTesterReported() {
        publishTester();
        specification("one", "AC-1");
        assertNull(specifications.of(WORK_ITEM).getFirst().coverage());

        report("coder", "1.0.0", "\"defectsFound\":false");

        assertNull(specifications.of(WORK_ITEM).getFirst().coverage());
    }

    @Test
    void reportsNothingForATesterOfAnOlderVersion() {
        publishTester();
        specification("one", "AC-1");
        report("tester", "1.0.0", "\"defectsFound\":false");

        assertEquals(
                List.of(new Entry("AC-1", NOT_REPORTED, List.of(), "")),
                specifications.of(WORK_ITEM).getFirst().coverage().criteria());
    }

    @Test
    void keepsTheCoverageWithTheVersionThatWasTested() {
        specification("one", "AC-1");
        report("tester", "4.0.0", criteria("AC-1", true));
        specification("two", "AC-1");

        var versions = specifications.of(WORK_ITEM);

        assertEquals(COVERED, versions.getFirst().coverage().criteria().getFirst().state());
        assertNull(versions.getLast().coverage());
        assertTrue(versions.getLast().content().summary().equals("two"));
    }

    private void publishTester() {
        agents.published.add(new AgentVersion(
                "tester", new AgentVersionNumber(1, 3, 0), "claude", "high", "You test.", List.of(), 500, List.of(),
                "hash", new ProducedType("report", "4.0.0"), ChangePolicy.COLLECT, 0));
    }

    private static String criteria(String id, boolean covered) {
        return "\"criteria\":[{\"id\":\"%s\",\"covered\":%s,\"tests\":[\"T\"],\"reason\":\"\"}]".formatted(id, covered);
    }

    private RunId specification(String summary, String... ids) {
        var criteria = java.util.Arrays.stream(ids)
                .map("{\"id\":\"%s\",\"text\":\"It works\"}"::formatted)
                .collect(java.util.stream.Collectors.joining(","));
        return store("specify", "analyst", "specification", "1.0.0", """
                {"summary":"%s","criteria":[%s],"assumptions":["in euros"],"outOfScope":[],"designNotes":""}"""
                .formatted(summary, criteria));
    }

    private void report(String role, String version, String fields) {
        store(role, role, "report", version, "{\"output\":\"Done.\"," + fields + "}");
    }

    private RunId store(String stage, String role, String type, String version, String content) {
        var run = new RunId(new UUID(1, ++runs));
        artifacts.store(new NewArtifact(
                UUID.randomUUID(), WORK_ITEM, stage, type, version, run, 1, Map.of("agentRole", role),
                content.getBytes(StandardCharsets.UTF_8)));
        return run;
    }

    private static RunHistoryReport.Run run(RunId id) {
        return new RunHistoryReport.Run(
                id, "specify", "analyst", "1.0.0", "SUCCEEDED", 1, Instant.EPOCH, List.of(), List.of(), List.of(),
                null, false);
    }
}
