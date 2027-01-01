package dev.asf.agentexecution.core.application.findagentrole;

import java.util.Map;
import dev.asf.agentexecution.core.domain.model.ReviewCounts;
import dev.asf.agentexecution.core.domain.model.ReviewedChange;
import dev.asf.agentexecution.core.domain.port.ReviewedChanges;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.FakeEvaluations;
import dev.asf.agentexecution.core.ExternalToolOffers;
import dev.asf.agentexecution.core.InMemoryCanaries;
import dev.asf.agentexecution.core.InMemoryExternalTools;
import dev.asf.toolgateway.api.ToolServers;
import dev.asf.agentexecution.core.InMemoryReleases;
import dev.asf.agentexecution.core.InMemoryVersions;
import dev.asf.agentexecution.core.ReleaseRule;
import dev.asf.agentexecution.core.RoleDetails;
import dev.asf.agentexecution.core.RoleDetails.Action;
import dev.asf.agentexecution.core.VersionInUse;
import dev.asf.agentexecution.core.VersionScore;
import dev.asf.agentexecution.core.VersionScores;
import dev.asf.agentexecution.core.application.findversionsinuse.FindVersionsInUseQuery;
import dev.asf.agentexecution.core.application.findversionsinuse.FindVersionsInUseQueryHandler;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.agentexecution.core.domain.model.VersionCost;
import dev.asf.quality.api.AgentEvaluations.Score;
import dev.asf.quality.api.AgentEvaluations.Standing;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What people see of versions, and what they may do with each. */
class FindAgentRoleQueryHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-25T00:00:00Z");
    private static final Action POSSIBLE = new Action(true, false, null);
    private static final Action WITH_REASON = new Action(true, true, null);

    private final InMemoryVersions versions = InMemoryVersions.of("coder", "1.0.0", "1.1.0", "1.10.0", "1.9.0");
    private final InMemoryReleases releases = new InMemoryReleases();
    private final InMemoryCanaries canaries = new InMemoryCanaries();
    private final FakeEvaluations evaluations = new FakeEvaluations();

    @BeforeEach
    void release() {
        releases.add(AgentRelease.initial("coder", new AgentVersionNumber(1, 0, 0), Instant.EPOCH));
    }

    @Test
    void showsEveryVersionWithWhereItCameFrom() {
        versions.versions.add(InMemoryVersions.published("coder", "1.1.1000", VersionApproval.APPROVED, "read_file"));

        var role = role("ann");

        assertEquals(
                List.of("1.0.0", "1.1.0", "1.1.1000", "1.9.0", "1.10.0"),
                role.versions().stream().map(one -> one.settings().version()).toList());
        assertEquals("1.0.0", role.released());
        assertNull(role.canary());
        assertFalse(role.hasSuite());
        assertEquals(List.of("claude", "claude-small"), role.choices().models());
        assertEquals("low", role.choices().efforts().getFirst());
        assertTrue(role.choices().tools().contains("run_command"));
        var folder = role.versions().getFirst().settings();
        assertNull(folder.base());
        assertNull(folder.publishedBy());
        var portal = version(role, "1.1.1000");
        assertEquals("1.0.0", portal.settings().base());
        assertEquals("ann", portal.settings().publishedBy());
        assertEquals("bob", portal.settings().decidedBy());
        assertEquals(List.of("read_file"), portal.additionalTools());
        assertFalse(handler().handle(new FindAgentRoleQuery("nobody", "ann")).isSuccess());
    }

    @Test
    void anAuditorGetsNoAction() {
        var role = role("eve");

        assertFalse(role.mayDecide());
        role.versions().forEach(version -> assertNull(version.actions()));
        assertEquals(4, role.versions().size());
    }

    @Test
    void aRoleWithoutASuiteNeedsAReasonAndCannotBeEvaluated() {
        var actions = version(role("ann"), "1.1.0").actions();

        assertEquals(new Action(false, false, "The role coder has no suite"), actions.evaluate());
        assertEquals(WITH_REASON, actions.release());
        assertEquals(WITH_REASON, actions.canary());
        assertNull(actions.approve());
        assertNull(actions.decline());
    }

    /** The words are those of the rule itself, which the action answers with. */
    @Test
    void aRefusalHasTheTextOfTheRule() {
        evaluations.standing = new Standing(true, true, false, "coder@1.1.0 failed against coder@1.0.0 on the suites basics");
        versions.versions.add(InMemoryVersions.published("coder", "1.1.1000", VersionApproval.WAITING, "read_file"));
        versions.versions.add(InMemoryVersions.published("coder", "1.1.1001", VersionApproval.DECLINED, "read_file"));
        var rule = new ReleaseRule(versions, releases, evaluations);
        var role = role("ann");

        for (var number : List.of("1.1.0", "1.1.1000", "1.1.1001")) {
            var refusal = ((ReleaseRule.Answer.Refused) rule.check("coder", number, "why")).reason();
            assertEquals(new Action(false, false, refusal), version(role, number).actions().release());
            assertEquals(new Action(false, false, refusal), version(role, number).actions().canary());
        }
        assertEquals(POSSIBLE, version(role, "1.1.0").actions().evaluate());

        evaluations.standing = new Standing(true, true, true, null);
        assertEquals(POSSIBLE, version(role("ann"), "1.1.0").actions().release());
    }

    @Test
    void theReleasedVersionAndASecondCanaryAreRefused() {
        var released = version(role("ann"), "1.0.0").actions();
        var text = "coder@1.0.0 is the released version: all new work gets it";
        assertEquals(new Action(false, false, text), released.release());
        assertEquals(new Action(false, false, text), released.canary());

        var canary = canary("1.1.0");
        var role = role("ann");

        assertEquals("1.1.0", role.canary());
        assertEquals(
                new Action(false, false,
                        "The role coder has a running canary already: coder@1.1.0 (%s)".formatted(canary.id())),
                version(role, "1.9.0").actions().canary());
        assertEquals(WITH_REASON, version(role, "1.1.0").actions().release());
        // One that was released before needs neither.
        releases.add(releases.latest("coder").orElseThrow()
                .followedBy(new AgentVersionNumber(1, 9, 0), "ann", "why", false, NOW));
        assertEquals(POSSIBLE, version(role("ann"), "1.0.0").actions().release());
    }

    @Test
    void thePublisherOfAVersionThatWaitsMayOnlyDeclineIt() {
        versions.versions.add(InMemoryVersions.published("coder", "1.1.1000", VersionApproval.WAITING, "read_file"));

        var own = version(role("ann"), "1.1.1000").actions();
        assertEquals(
                new Action(false, false, "You published coder@1.1.1000: another operator must approve it"),
                own.approve());
        assertEquals(WITH_REASON, own.decline());
        assertEquals(POSSIBLE, version(role("bob"), "1.1.1000").actions().approve());
        assertEquals(List.of("read_file"), version(role("bob"), "1.1.1000").additionalTools());

        versions.versions.add(InMemoryVersions.published("coder", "1.1.1001", VersionApproval.DECLINED, "read_file"));
        var decided = version(role("cid"), "1.1.1001").actions();
        assertEquals(new Action(false, false, "coder@1.1.1001 was declined by bob already"), decided.approve());
        assertEquals(decided.approve(), decided.decline());
    }

    @Test
    void namesWhyAScoreIsMissing() {
        assertEquals(new VersionScore(null, null, null, "NO_SUITE"), role("ann").versions().getFirst().score());

        evaluations.standing = new Standing(true, false, false, "never");
        evaluations.scores.put("1.1.0", new Score(true, 30, 36, NOW));
        var role = role("ann");

        assertTrue(role.hasSuite());
        assertEquals(new VersionScore(null, null, null, "NOT_EVALUATED"), version(role, "1.0.0").score());
        assertEquals(new VersionScore(30, 36, NOW, null), version(role, "1.1.0").score());
    }

    // ---- the table of versions in use

    @Test
    void theTableHasTheReleasedVersionAndTheCanaryOfEachRole() {
        canary("1.1.0");
        versions.folder("tester", "1.0.0");
        releases.add(AgentRelease.initial("tester", new AgentVersionNumber(1, 0, 0), Instant.EPOCH));
        canaries.cost = new VersionCost(4, new BigDecimal("6"), false);

        var table = table();

        assertEquals(
                List.of("coder 1.0.0 RELEASED []", "coder 1.1.0 CANARY [demo]", "tester 1.0.0 RELEASED []"),
                table.stream()
                        .map(one -> "%s %s %s %s".formatted(
                                one.role(), one.version(), one.state(), one.repositories()))
                        .toList());
        assertEquals(
                new VersionInUse.WorkCost(30, 4, new BigDecimal("1.500000"), false, null), table.getFirst().cost());
        assertEquals(NOW.minus(Duration.ofDays(30)), canaries.costFrom);
    }

    @Test
    void theTableNamesWhyACostIsMissing() {
        assertEquals(new VersionInUse.WorkCost(30, 0, null, true, "NO_WORK"), table().getFirst().cost());

        versions.versions.clear();
        versions.versions.add(PublishedVersion.createExisting(
                new AgentVersion(
                        "coder", new AgentVersionNumber(1, 0, 0), "claude", "high", "You plan.", List.of(), 1, List.of(),
                        "hash", new ProducedType("scope-proposal", "1.0.0"), ChangePolicy.DISCARD, 0),
                null, null, Instant.EPOCH, null, VersionApproval.NOT_NEEDED, null, null, null));
        assertEquals("NO_WORK_ITEMS", table().getFirst().cost().missing());
    }

    private List<VersionInUse> table() {
        return new FindVersionsInUseQueryHandler(
                        versions, releases, canaries, new VersionScores(evaluations), Clock.fixed(NOW, ZoneOffset.UTC))
                .handle(new FindVersionsInUseQuery())
                .getResponse();
    }

    private AgentCanary canary(String version) {
        var canary = AgentCanary.start(
                "coder", AgentVersionNumber.parse(version), List.of("demo"), new CanaryRules(10, 40, 30), BigDecimal.ONE,
                "ann", "why", false, NOW);
        canaries.add(canary);
        return canary;
    }

    private RoleDetails role(String user) {
        return handler().handle(new FindAgentRoleQuery("coder", user)).getResponse();
    }

    /** Everybody but the auditor eve is an operator. */
    private FindAgentRoleQueryHandler handler() {
        return new FindAgentRoleQueryHandler(
                versions, releases, canaries, evaluations, user -> !user.equals("eve"), Set.of("claude-small", "claude"),
                new ExternalToolOffers(ToolServers.NONE, new InMemoryExternalTools()), noReviews());
    }

    private static ReviewedChanges noReviews() {
        return new ReviewedChanges() {
            @Override
            public void add(ReviewedChange change) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Map<AgentVersionNumber, ReviewCounts> of(String role) {
                return Map.of();
            }
        };
    }

    private static RoleDetails.Version version(RoleDetails role, String number) {
        return role.versions().stream()
                .filter(one -> one.settings().version().equals(number))
                .findFirst()
                .orElseThrow();
    }
}
