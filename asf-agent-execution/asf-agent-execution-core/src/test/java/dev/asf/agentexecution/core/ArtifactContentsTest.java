package dev.asf.agentexecution.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.knowledge.api.StoredArtifact;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ArtifactContentsTest {

    @Test
    void readsAChangeSetOfAnEarlierReleaseFromItsJson() {
        var json = "{\"baseCommit\":\"abc\",\"patch\":\"+caf\\u00e9\\n\",\"threeWay\":true}";

        var changes = ArtifactContents.changeSet(
                artifact("1.0.0", Map.of(), json.getBytes(StandardCharsets.UTF_8)));

        assertEquals(new RunChanges("abc", Patch.of("+caf\u00e9\n".getBytes(StandardCharsets.UTF_8)), true), changes);
    }

    @Test
    void readsAChangeSetAsTheRawPatchWithItsFactsInTheAttributes() {
        var bytes = new byte[] {'+', (byte) 0xE9, '\n'};

        var changes = ArtifactContents.changeSet(
                artifact("2.0.0", Map.of("baseCommit", "abc", "threeWay", "false"), bytes));

        assertEquals(new RunChanges("abc", Patch.of(bytes), false), changes);
    }

    @Test
    void refusesAChangeSetOfAVersionThatItDoesNotKnow() {
        var artifact = artifact("3.0.0", Map.of("baseCommit", "abc", "threeWay", "false"), new byte[0]);

        assertThrows(IllegalStateException.class, () -> ArtifactContents.changeSet(artifact));
    }

    @Test
    void readsAReportWithoutFindingsAsItsOutput() {
        assertEquals("# Done", text("{\"output\":\"# Done\",\"defectsFound\":false}"));
        assertEquals("# Done", text("{\"output\":\"# Done\",\"defectsFound\":false,\"findings\":[]}"));
        // Another type may use the field for something else.
        assertEquals("x", text("{\"output\":\"x\",\"findings\":[\"a\"]}"));
    }

    @Test
    void addsWhatAReportSaysAboutTheCriteriaToTheText() {
        assertEquals(
                """
                Tested.

                ## Acceptance criteria

                - AC-1: covered by `RoundingTest.halves`, `RoundingTest.zero`
                - AC-2: not covered: no fixture
                - AC-3: not covered""",
                text("""
                        {"output":"Tested.","defectsFound":false,"criteria":[
                          {"id":"AC-1","covered":true,"tests":["RoundingTest.halves","RoundingTest.zero"],"reason":""},
                          {"id":"AC-2","covered":false,"tests":[],"reason":"no fixture"},
                          {"id":"AC-3","covered":true,"tests":[" "],"reason":""}]}"""));
        assertEquals("Tested.", text("{\"output\":\"Tested.\",\"defectsFound\":false,\"criteria\":[]}"));
        // The criteria of a check report are measurements of the factory.
        assertEquals("x", text("{\"output\":\"x\",\"criteria\":[{\"name\":\"tests\",\"met\":true}]}"));
    }

    @Test
    void addsTheFindingsToTheText() {
        var report = """
                {"output":"Reviewed.","defectsFound":true,"findings":[
                  {"severity":"high","category":"security","path":"src/A.java","line":12,
                   "problem":"SQL from input","consequence":"data can be read"},
                  {"severity":"low","category":"style","path":"src/B.java","line":0,
                   "problem":"no docs","consequence":""}]}""";

        assertEquals("""
                Reviewed.

                ## Findings

                - high security `src/A.java:12`: SQL from input
                  Consequence: data can be read
                - low style `src/B.java`: no docs""", text(report));
    }

    @Test
    void readsBothOlderReportVersionsAsBeforeAndTheFindingsOfAReview() {
        // The fields that version 3.0.0 added are not part of the text.
        assertEquals("# Done", text("{\"output\":\"# Done\",\"defectsFound\":false,\"findings\":[],"
                + "\"suggestedTests\":[\"a test\"],\"earlierFindings\":[{\"id\":1,\"state\":\"open\",\"reason\":\"r\"}]}"));
    }

    @Test
    void refusesALineBelowZeroAndAFindingWithoutAProblem() {
        var finding = "{\"findings\":[{\"severity\":\"low\",\"line\":%d,\"problem\":\"%s\"}]}";

        assertTrue(ArtifactContents.findingsProblem(finding.formatted(-1, "p")).isPresent());
        assertTrue(ArtifactContents.findingsProblem(finding.formatted(0, " ")).isPresent());
        assertTrue(ArtifactContents.findingsProblem(finding.formatted(0, "p")).isEmpty());
    }

    private static String text(String report) {
        return ArtifactContents.reportText(report.getBytes(StandardCharsets.UTF_8));
    }

    private static StoredArtifact artifact(String schemaVersion, Map<String, String> attributes, byte[] content) {
        return new StoredArtifact(
                new ArtifactRecord(
                        UUID.randomUUID(),
                        new WorkItemId(UUID.randomUUID()),
                        "implement",
                        "change-set",
                        1,
                        null,
                        0,
                        schemaVersion,
                        "0".repeat(64),
                        content.length,
                        attributes,
                        Instant.EPOCH),
                content);
    }
}
