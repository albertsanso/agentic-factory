package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.StageOutput;
import dev.asf.governance.api.GateRecord;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.Severity;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.api.FindingRecord;
import dev.asf.quality.api.Verdict;
import dev.asf.quality.api.VerificationRecord;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PullRequestDescriptionTest {

    private static final FactoryAddress NOWHERE = new FactoryAddress(null, false);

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
                "Add an endpoint", gates(), List.of(report("coder", "Changed it"), report("tester", "Passed")), List.of(), ID, NOWHERE);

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
                List.of(report("coder", "Ping @alice and @acme/team, see #123.\nFixes #12\ncloses acme/other#7 and Resolved: #8")), List.of(),
                ID,
                NOWHERE);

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
                "x", null, List.of(report("coder", "a".repeat(100_000))), List.of(), ID, NOWHERE);

        assertEquals(PullRequestDescription.MAX_BODY, body.length());
        assertTrue(body.endsWith("limit of the platform._\n"));
    }

    @Test
    void theLinkNeedsAPublicUrl() {
        for (var portal : List.of(true, false)) {
            var linked = PullRequestDescription.body(
                    "x", null, List.of(), List.of(), ID, new FactoryAddress("https://factory.example.org/", portal));

            assertTrue(linked.contains("[" + ID + "](https://factory.example.org" + (portal ? "/portal" : "")
                    + "/work-items/" + ID + ")"), linked);
            for (var none : java.util.Arrays.asList(null, "", " ")) {
                var plain = PullRequestDescription.body(
                        "x", null, List.of(), List.of(), ID, new FactoryAddress(none, portal));
                assertFalse(plain.contains("http"), plain);
                assertTrue(plain.contains("`" + ID + "`"), plain);
            }
        }
    }

    @Test
    void theCommitMessageIsTheTitleAndTheTrailer() {
        var message = PullRequestDescription.commitMessage("Add it @bob\nFixes #3, done by agent", ID);

        assertEquals("Add it @bob\n\nASF-Work-Item: " + ID + "\n", message);
        assertFalse(message.contains("agent"));
    }

    @Test
    void listsOpenAndAcceptedFindingsAndDisarmsTheirWords() {
        var verifications = List.of(new VerificationRecord("test", Verdict.PASSED, List.of(
                new FindingRecord(Severity.LOW, "dependencies", "pom.xml", 0,
                        "New dependency org.a:b from repo.maven.apache.org, licence MIT, see @bob", null, null),
                new FindingRecord(Severity.HIGH, "secrets", "A.java", 3, "A credential", "guard", "fixes #4"))));

        var body = PullRequestDescription.body("x", null, List.of(), verifications, ID, NOWHERE);

        assertTrue(body.contains("- low `dependencies` `pom.xml`: New dependency org.a:b"), body);
        assertTrue(body.contains("licence MIT, see `@bob`"), body);
        assertTrue(body.contains("- high `secrets` `A.java:3`: A credential — accepted by `guard`: `fixes #4`"), body);
    }

    @Test
    void showsTheCoverageOnlyIfAGainWasChecked() {
        var gain = new dev.asf.quality.api.CriterionRecord(
                "coverage-gain", "higher", "50.0% (1 of 2 lines) before, 100.0% (2 of 2 lines) with the change", true);
        var other = new dev.asf.quality.api.CriterionRecord("coverage", "at least 80%", "90.0%", true);

        var with = PullRequestDescription.body(
                "x", null, List.of(), List.of(new VerificationRecord("check", Verdict.PASSED, List.of(), List.of(gain))),
                ID, NOWHERE);
        var without = PullRequestDescription.body(
                "x", null, List.of(), List.of(new VerificationRecord("test", Verdict.PASSED, List.of(), List.of(other))),
                ID, NOWHERE);

        assertTrue(with.contains("## Coverage") && with.contains("50.0% (1 of 2 lines) before"), with);
        assertTrue(!without.contains("Coverage"), without);
        assertTrue(without.equals(PullRequestDescription.body(
                "x", null, List.of(), List.of(new VerificationRecord("test", Verdict.PASSED, List.of())), ID, NOWHERE)));
    }
}
