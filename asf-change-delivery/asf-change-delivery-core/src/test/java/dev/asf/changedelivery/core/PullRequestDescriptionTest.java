package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.StageOutput;
import dev.asf.governance.api.GateRecord;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PullRequestDescriptionTest {

    private static final WorkItemId ID = new WorkItemId(new UUID(0, 9));

    private static GateRecord gates() {
        return new GateRecord(
                new GateRecord.Assessment(
                        new RiskTier(2),
                        List.of(new GateRecord.Reason("source", new RiskTier(2), List.of("src/A.java"), null))),
                List.of(new GateRecord.DecidedGate(
                        "test",
                        new RiskTier(2),
                        List.of(new GateRecord.Decision(
                                "code-owner", "owner", true, null, "abc123", Instant.parse("2026-01-01T00:00:00Z"))))));
    }

    private static StageOutput report(String role, String text) {
        return new StageOutput("implement", role, text, false);
    }

    @Test
    void theTitleIsTheFirstLineCutAt72Characters() {
        assertEquals("Add an endpoint", PullRequestDescription.title("Add an endpoint\nwith details", ID));
        var title = PullRequestDescription.title("x".repeat(100), ID);
        assertEquals(72, title.length());
        assertTrue(title.endsWith("…"));
        assertEquals("x".repeat(72), PullRequestDescription.title("x".repeat(72), ID));
        assertEquals("Work item " + ID, PullRequestDescription.title("  ", ID));
    }

    @Test
    void theSectionsComeInTheOrderOfTheDesign() {
        var body = PullRequestDescription.body(
                "Add an endpoint", gates(), List.of(report("coder", "Changed it"), report("tester", "Passed")), ID, null);

        var order = List.of(
                body.indexOf("## Intent"),
                body.indexOf("## Risk"),
                body.indexOf("## Approvals"),
                body.indexOf("## Reports of the agents"),
                body.indexOf("Work item `" + ID + "`"));
        assertEquals(order.stream().sorted().toList(), order);
        assertFalse(order.contains(-1));
        assertTrue(body.contains("Tier 2"));
        assertTrue(body.contains("by `owner`"));
        assertTrue(body.contains("change `abc123`"));
        assertTrue(body.indexOf("### `coder`") < body.indexOf("### `tester`"));
        assertTrue(body.contains("_Written by an agent._"));
    }

    @Test
    void mentionsAndClosingKeywordsInReportsEndUpInCodeSpans() {
        var body = PullRequestDescription.body(
                "Thanks @reviewer, see #5",
                null,
                List.of(report("coder", "Ping @alice and @acme/team, see #123.\nFixes #12\ncloses acme/other#7 and Resolved: #8")),
                ID,
                null);

        assertTrue(body.contains("Thanks @reviewer, see #5"));
        assertTrue(body.contains("`@alice`"));
        assertTrue(body.contains("`@acme/team`"));
        assertTrue(body.contains("`#123`"));
        assertTrue(body.contains("`Fixes #12`"));
        assertTrue(body.contains("`closes acme/other#7`"));
        assertTrue(body.contains("`Resolved: #8`"));
        assertFalse(body.contains(" @alice"));
        assertFalse(body.contains("\nFixes #12"));
    }

    @Test
    void theBodyIsCutAtTheLimitWithANote() {
        var body = PullRequestDescription.body(
                "x", null, List.of(report("coder", "a".repeat(100_000))), ID, null);

        assertEquals(PullRequestDescription.MAX_BODY, body.length());
        assertTrue(body.endsWith("limit of the platform._\n"));
    }

    @Test
    void theLinkNeedsAPublicUrl() {
        var linked = PullRequestDescription.body("x", null, List.of(), ID, "https://factory.example.org/");
        var plain = PullRequestDescription.body("x", null, List.of(), ID, null);

        assertTrue(linked.contains("[" + ID + "](https://factory.example.org/work-items/" + ID + ")"));
        assertFalse(plain.contains("http"));
    }

    @Test
    void theCommitMessageIsTheTitleAndTheTrailer() {
        var message = PullRequestDescription.commitMessage("Add it @bob\nFixes #3, done by agent", ID);

        assertEquals("Add it @bob\n\nASF-Work-Item: " + ID + "\n", message);
        assertFalse(message.contains("agent"));
    }
}
