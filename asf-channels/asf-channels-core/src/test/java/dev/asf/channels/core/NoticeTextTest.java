package dev.asf.channels.core;

import static dev.asf.channels.core.World.GATE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.channels.core.domain.model.BudgetSpent;
import dev.asf.channels.core.domain.model.MessageContent;
import dev.asf.channels.core.domain.model.MessageKind;
import dev.asf.channels.core.domain.model.WorkResult;
import dev.asf.governance.api.BudgetScope;
import dev.asf.governance.api.GateDecisions;
import dev.asf.workmanagement.api.WorkItemView;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class NoticeTextTest {

    private final World world = new World();

    /** Every message that there is about the work as it is now. */
    private List<MessageContent> all() {
        var text = world.text;
        var work = world.work();
        var gate = world.gates.find(GATE).orElseThrow();
        var budget = new BudgetSpent(BudgetScope.RUN, BigDecimal.ONE, BigDecimal.ONE);
        var all = new ArrayList<MessageContent>();
        for (var kind : MessageKind.values()) {
            all.add(text.asking(work, gate, kind));
        }
        all.add(text.waiting(work, gate));
        all.add(text.decided(work, gate));
        all.add(text.noLongerNeedsYou(work));
        all.add(text.blocked(work));
        all.add(text.budgetUsedUp(work, budget));
        all.add(text.goesOn(work));
        for (var result : WorkResult.values()) {
            all.add(text.result(work, result, null));
        }
        return all;
    }

    @Test
    void holdsTheFirstLineOfTheIntentAndALinkToThePortal() {
        var content = world.text.blocked(world.work());

        assertEquals("Add a rate limit", content.title());
        assertEquals(
                "https://factory.example/portal/work-items/" + World.WORK.value(),
                content.links().getFirst().url());
    }

    @Test
    void aMessageAboutAnActionOnProductionShowsWhatAnApprovalStarts() {
        world.action = "Go back: Runbook shop@1.0.0 starts the workflow deploy.yml at main with commit=abc";
        var gate = world.gates.find(GATE).orElseThrow();

        var content = world.text.asking(world.work(), gate, MessageKind.FIRST);

        assertTrue(content.facts().contains("Action: " + world.action));
    }

    @Test
    void aGateThatNeedsSignaturesOffersNoApprovalAndLinksToThePortal() {
        world.needsSignature = true;
        var gate = world.gates.find(GATE).orElseThrow();

        var content = world.text.asking(world.work(), gate, MessageKind.FIRST);

        assertTrue(content.decide().needsSignature());
        assertTrue(content.facts().stream().anyMatch(fact -> fact.contains("signature")));
        assertEquals("Sign in the portal", content.links().getFirst().label());
        assertEquals(
                "https://factory.example/portal/work-items/" + World.WORK.value(),
                content.links().getFirst().url());
    }

    @Test
    void aMessageAboutAGateWithoutSignaturesKeepsTheFingerprintOfAnEarlierRelease() {
        var decide = new MessageContent.Decide(GATE, "digest");

        assertEquals("Decide[gateId=" + GATE + ", digest=digest]", decide.toString());
    }

    @Test
    void shortensALongTitleWithoutCuttingACharacterInHalf() {
        world.description = "x".repeat(148) + "😀".repeat(20);

        var title = NoticeText.title(world.work());

        assertTrue(title.length() <= NoticeText.TITLE_LENGTH);
        assertEquals("x".repeat(148) + "…", title);
    }

    @Test
    void theTitleStaysApartFromTheWordsOfTheFactory() {
        world.description = "Fix <!channel> & <https://evil.example|this>";

        for (var content : all()) {
            assertEquals(world.description, content.title());
            assertFalse(content.headline().contains("<"));
            assertFalse(content.facts().toString().contains("<"));
        }
    }

    @Test
    void neverHoldsTheReasonOfABlockNorAComment() {
        world.blockedReason = "SECRET question of the agent";
        world.decisions.add(new GateDecisions.Decision("code-owner", "cora", false, world.now));

        assertFalse(all().toString().contains("SECRET"));
        // A decision has no place for a comment at all.
        assertEquals(
                List.of("role", "approver", "approved", "decidedAt"),
                java.util.Arrays.stream(GateDecisions.Decision.class.getRecordComponents())
                        .map(java.lang.reflect.RecordComponent::getName)
                        .toList());
    }

    @Test
    void namesWorkFromARequirementWithoutItsTitle() {
        world.description = "A title that the planner wrote";
        world.requirement = new WorkItemView.Requirement(12, 3, "S2", List.of("C1"), null);

        for (var content : all()) {
            assertEquals("Requirement 12, S2", content.title());
            assertFalse(content.toString().contains("planner wrote"));
        }
    }

    @Test
    void aBrokenBranchNamesTheRepositoryTheCommitAndWhereToReadIt() {
        var content = world.text.brokenBranch(world.work(), "0123456789abcdef", "https://example.test/c/1");

        assertEquals("A base branch is broken", content.headline());
        assertEquals(java.util.List.of("Repository: shop", "Commit: 0123456789ab"), content.facts());
        assertEquals("https://example.test/c/1", content.links().getFirst().url());
        assertFalse(content.toString().contains("details that stay here"));
    }

    @Test
    void aMessageAboutAReleaseNamesProjectAndVersionWithALinkAndOffersNoDecision() {
        var release = world.releases.find("payments", 3, List.of()).orElseThrow();
        var all = new ArrayList<MessageContent>();
        for (var kind : MessageKind.values()) {
            all.add(world.text.askingForRelease("payments", 3, release, kind));
        }
        all.add(world.text.releaseWaiting("payments", 3, release));
        all.add(world.text.releaseSettled("payments", 3, release));
        all.add(world.text.releaseNoLongerNeedsYou("payments", 3, release));

        for (var message : all) {
            assertEquals("payments 1.2.0", message.title());
            assertEquals(
                    List.of("https://factory.example/portal/projects/payments/releases/3"),
                    message.links().stream().map(MessageContent.Link::url).toList());
            assertTrue(message.decide() == null, message.toString());
        }
        assertTrue(all.getFirst().facts().getFirst().contains("signature"));
    }

    @Test
    void aMessageAboutARegressionHoldsNumbersAndNamesOfTheConfigurationOnly() {
        var regression = world.regressions.find(java.util.UUID.randomUUID(), java.util.Set.of()).orElseThrow();

        var content = world.text.regression(regression);

        assertEquals("A deployment to production made things worse", content.headline());
        assertTrue(content.title() == null && content.decide() == null, content.toString());
        assertEquals(
                List.of("Repository: shop", "Commit: aaaaaaaaaaaa", "errors: 1.0 before, 2.0 after"),
                content.facts());
        assertEquals("https://factory.example/portal/", content.links().getFirst().url());
    }
}
