package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.Specification;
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
                        GateRecord.Subject.CHANGE,
                        new RiskTier(2), java.time.Instant.EPOCH,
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
                "Add an endpoint", null, gates(), List.of(report("coder", "Changed it"), report("tester", "Passed")), List.of(), ID, NOWHERE);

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

    private static Specification specification(String text, Specification.Coverage coverage) {
        return new Specification(
                2, "specify", "analyst", new dev.asf.platform.kernel.RunId(new UUID(0, 1)), Instant.EPOCH, "sha-2",
                "Totals are rounded. " + text,
                List.of(new Specification.Criterion("AC-1", "Halves\nround up. " + text),
                        new Specification.Criterion("AC-2", "Zero stays zero"),
                        new Specification.Criterion("AC-3", "Negative totals round too")),
                List.of("In euros. " + text), List.of("Taxes. " + text), "Use a helper. " + text, coverage);
    }

    private static final Specification.Coverage COVERAGE = new Specification.Coverage("tester", List.of(
            new Specification.CriterionCoverage("AC-1", Specification.State.COVERED, List.of("RoundingTest.halves"), ""),
            new Specification.CriterionCoverage("AC-2", Specification.State.NOT_COVERED, List.of(), "no fixture"),
            new Specification.CriterionCoverage("AC-3", Specification.State.NOT_REPORTED, List.of(), "")));

    @Test
    void theBriefOfACampaignStandsAsTheSpecificationWithWhoApprovedIt() {
        var specification = new Specification(
                1, null, "", null, Instant.EPOCH, "digest", "Update log4j",
                List.of(new Specification.Criterion("C1", "It is updated")), List.of(), List.of(), "", null);
        var brief = new dev.asf.workmanagement.api.BriefView(
                java.util.UUID.randomUUID(), true, "Update log4j", "Move", List.of(), "digest", "ops",
                Instant.parse("2026-01-01T00:00:00Z"));

        var body = PullRequestDescription.body(
                "Update", specification, null, List.of(), List.of(), ID, NOWHERE, brief);

        assertTrue(
                body.contains("_Version 1, the brief of its campaign, approved by `ops` at 2026-01-01T00:00:00Z._"), body);
        assertTrue(body.contains("- `C1` It is updated"), body);
    }

    @Test
    void theSpecificationSaysWhichTestsCoverEachCriterionAndWhoApprovedIt() {
        var gates = new GateRecord(
                new GateRecord.Assessment(new RiskTier(0), List.of()),
                List.of(new GateRecord.DecidedGate(
                        "specify",
                        GateRecord.Subject.SPECIFICATION,
                        new RiskTier(0), java.time.Instant.EPOCH,
                        List.of(new GateRecord.Decision(
                                "requester", "ann", true, null, "sha-2", Instant.parse("2026-01-01T00:00:00Z"))))));

        var body = PullRequestDescription.body(
                "Round it", specification("", COVERAGE), gates, List.of(), List.of(), ID, NOWHERE);

        assertTrue(body.indexOf("## Intent") < body.indexOf("## Specification"));
        assertTrue(body.indexOf("## Specification") < body.indexOf("## Risk"));
        assertTrue(body.contains("_Version 2, written by the agent `analyst` and approved by `ann` at 2026-01-01T00:00:00Z._"));
        assertTrue(body.contains("- `AC-1` Halves round up.\n  - Covered by `RoundingTest.halves`\n"), body);
        assertTrue(body.contains("- `AC-2` Zero stays zero\n  - **No test covers it**: no fixture\n"), body);
        assertTrue(body.contains("- `AC-3` Negative totals round too\n  - **Not reported:**"), body);
        assertTrue(body.contains("is what the agent `tester` reports"));
        assertTrue(body.contains("### Assumptions\n\n- In euros.\n"), body);
        assertTrue(body.contains("### Out of scope\n\n- Taxes.\n"), body);
        // Nobody approved the change, as its tier asks nobody.
        assertTrue(body.contains("## Approvals\n\nNo gate: the tier needs no approval."), body);
    }

    @Test
    void criteriaThatNobodyTestedAreNotReported() {
        var body = PullRequestDescription.body(
                "Round it", specification("", null), null, List.of(), List.of(), ID, NOWHERE);

        assertEquals(3, body.split("\\*\\*Not reported:\\*\\*", -1).length - 1);
        assertFalse(body.contains("Covered by"));
        assertFalse(body.contains("approved by"));
    }

    @Test
    void mentionsAndClosingKeywordsInASpecificationHaveNoEffect() {
        var body = PullRequestDescription.body(
                "Round it", specification("Closes #7, says @octocat", COVERAGE), null, List.of(), List.of(), ID, NOWHERE);

        assertEquals(5, body.split("`Closes #7`, says `@octocat`", -1).length - 1, body);
        assertEquals(5, body.split("#7", -1).length - 1);
        assertEquals(5, body.split("@octocat", -1).length - 1);
    }

    @Test
    void mentionsAndClosingKeywordsInReportsEndUpInCodeSpans() {
        var body = PullRequestDescription.body(
                "Thanks @reviewer, see #5", null,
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
                "x", null, null, List.of(report("coder", "a".repeat(100_000))), List.of(), ID, NOWHERE);

        assertEquals(PullRequestDescription.MAX_BODY, body.length());
        assertTrue(body.endsWith("limit of the platform._\n"));
    }

    @Test
    void theLinkNeedsAPublicUrl() {
        for (var portal : List.of(true, false)) {
            var linked = PullRequestDescription.body(
                    "x", null, null, List.of(), List.of(), ID, new FactoryAddress("https://factory.example.org/", portal));

            assertTrue(linked.contains("[" + ID + "](https://factory.example.org" + (portal ? "/portal" : "")
                    + "/work-items/" + ID + ")"), linked);
            for (var none : java.util.Arrays.asList(null, "", " ")) {
                var plain = PullRequestDescription.body(
                        "x", null, null, List.of(), List.of(), ID, new FactoryAddress(none, portal));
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

        var body = PullRequestDescription.body("x", null, null, List.of(), verifications, ID, NOWHERE);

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
                "x", null, null, List.of(), List.of(new VerificationRecord("check", Verdict.PASSED, List.of(), List.of(gain))),
                ID, NOWHERE);
        var without = PullRequestDescription.body(
                "x", null, null, List.of(), List.of(new VerificationRecord("test", Verdict.PASSED, List.of(), List.of(other))),
                ID, NOWHERE);

        assertTrue(with.contains("## Coverage") && with.contains("50.0% (1 of 2 lines) before"), with);
        assertTrue(!without.contains("Coverage"), without);
        assertTrue(without.equals(PullRequestDescription.body(
                "x", null, null, List.of(), List.of(new VerificationRecord("test", Verdict.PASSED, List.of())), ID, NOWHERE)));
    }

    @Test
    void thePullRequestOfAnIssueClosesThatIssueAloneAndMentionsNobody() {
        var issue = new dev.asf.workmanagement.api.WorkItemView.Issue(
                "https://github.com/acme/demo/issues/12", 12, "octo", java.time.Instant.EPOCH);
        var intent = "Fixes #5 for @ann, closes acme/demo#6\n\n```\nresolves #7 @bob\n```";

        var body = PullRequestDescription.body(
                intent, null, null, java.util.List.of(), java.util.List.of(),
                new WorkItemId(new UUID(0, 1)), NOWHERE, null, issue);

        assertTrue(body.startsWith("Closes acme/demo#12\n\n## Intent\n\n````\n" + intent + "\n````\n"), body);

        var title = PullRequestDescription.title(
                PullRequestDescription.titled(intent, issue), new dev.asf.platform.kernel.WorkItemId(new java.util.UUID(0, 1)));
        assertEquals("Fixes # 5 for @ ann, closes acme/demo# 6", title);
        assertEquals(
                "see https://github.com/o/r/issues/ 5 and GH- 4",
                PullRequestDescription.titled("see https://github.com/o/r/issues/5 and GH-4", issue));
    }

    @Test
    void theIntentOfOtherWorkStaysAsItIs() {
        assertEquals("Fixes #5", PullRequestDescription.titled("Fixes #5", null));
    }

    @Test
    void saysThatTheFactoryMayMergeOnlyWhereItCould() {
        var checks = java.util.List.of("test");
        var body = "## Intent\n\nx\n\n---\nWork item `1`\n";

        // Something that may pass by itself, or by a person, does not keep the notice back.
        var notice = PullRequestDescription.mergeNotice(java.util.List.of("FINDINGS", "STOPPED"), checks);
        var with = PullRequestDescription.withNotice(body, notice);
        assertTrue(with.contains("merges this pull request without a person once its checks pass"), with);
        assertTrue(with.endsWith("---\nWork item `1`\n"), with);

        for (var never : java.util.List.of("NOT_ALLOWED", "TIER", "NOT_ASSESSED", "WORKFLOW")) {
            assertEquals("", PullRequestDescription.mergeNotice(java.util.List.of(never), checks), never);
        }
        assertEquals("", PullRequestDescription.mergeNotice(java.util.List.of(), java.util.List.of()));
        assertEquals(body, PullRequestDescription.withNotice(body, ""));
    }
}
