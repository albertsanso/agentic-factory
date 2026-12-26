package dev.asf.agentexecution.core.application.findagentdecisions;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.agentexecution.core.AgentDecision;
import dev.asf.agentexecution.core.AgentDecision.Kind;
import dev.asf.agentexecution.core.InMemoryCanaries;
import java.net.URI;
import dev.asf.toolgateway.api.ToolServers;
import dev.asf.toolgateway.api.ToolServer;
import dev.asf.agentexecution.core.InMemoryExternalTools;
import dev.asf.agentexecution.core.InMemoryReleases;
import dev.asf.agentexecution.core.InMemoryVersions;
import dev.asf.agentexecution.core.application.judgecanaries.JudgeCanariesCommand;
import dev.asf.agentexecution.core.application.judgecanaries.JudgeCanariesCommandHandler;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import dev.asf.agentexecution.core.domain.model.CanaryLimit;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FindAgentDecisionsQueryHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-25T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final CanaryRules RULES = new CanaryRules(10, 40, 30);
    private static final AgentVersionNumber VERSION = new AgentVersionNumber(1, 1, 0);

    private final InMemoryVersions versions = InMemoryVersions.of("coder", "1.0.0", "1.1.0");
    private final InMemoryReleases releases = new InMemoryReleases();
    private final InMemoryCanaries canaries = new InMemoryCanaries();

    private final InMemoryExternalTools externalTools = new InMemoryExternalTools();
    private final ToolServers servers = new ToolServers(Map.of(
            "docs",
            new ToolServer(
                    "docs", URI.create("https://docs.test/mcp"), null, null, List.of("search", "get"),
                    Duration.ofSeconds(1))));

    @Test
    void namesExternalToolsThatWaitOrChangedUntilTheyAreApproved() {
        var digest = externalTools.seen("docs", "search", "query");
        externalTools.approve("docs__search", digest);
        externalTools.seen("docs", "search", "other");
        var waiting = externalTools.seen("docs", "get", "page");
        // A server that cannot be reached changes nothing: what was seen still waits.
        externalTools.failed("docs", "Connection refused");

        assertEquals(
                List.of("TOOL_WAITS docs__get", "TOOL_CHANGED docs__search"),
                decisions("ann").stream().map(one -> one.kind() + " " + one.tool()).toList());

        externalTools.approve("docs__get", waiting);
        assertEquals(List.of("docs__search"), decisions("ann").stream().map(AgentDecision::tool).toList());
        externalTools.withdraw("docs__search");
        assertEquals(List.of(), decisions("ann"));
    }

    @Test
    void theSweepNotesACanaryOnceItHasEnoughWorkItems() {
        var canary = canary(CanaryStatus.RUNNING, NOW, null, null);
        canaries.figures = new CanaryFigures(9, 0, 9, 0, BigDecimal.ONE);
        judge();
        assertEquals(Map.of(), canaries.ready);

        canaries.figures = new CanaryFigures(10, 0, 10, 0, BigDecimal.ONE);
        judge();
        assertEquals(Map.of(canary.id(), NOW), canaries.ready);
        assertEquals(CanaryStatus.RUNNING, canary.status());
    }

    @Test
    void aCanaryThatFallsBackAtTheMinimumIsNotReady() {
        var canary = canary(CanaryStatus.RUNNING, NOW, null, null);
        canaries.figures = new CanaryFigures(10, 9, 10, 9, BigDecimal.ONE);

        judge();

        assertEquals(CanaryStatus.FELL_BACK, canary.status());
        assertEquals(Map.of(), canaries.ready);
    }

    @Test
    void aRunningCanaryWaitsOnlyOnceItIsReady() {
        canary(CanaryStatus.RUNNING, NOW, null, null);
        assertEquals(List.of(), decisions("ann"));

        canaries.canaries.clear();
        var ready = canary(CanaryStatus.RUNNING, NOW.minusSeconds(60), null, NOW.minusSeconds(5));
        canaries.figures = new CanaryFigures(12, 0, 12, 0, BigDecimal.ONE);

        assertEquals(
                List.of(new AgentDecision(
                        Kind.CANARY_READY, "coder", "1.1.0", NOW.minusSeconds(5), ready.id(), 12, null, null, null, null)),
                decisions("ann"));
    }

    @Test
    void aCanaryThatFellBackIsShownForAWeek() {
        canary(CanaryStatus.FELL_BACK, daysAgo(9), daysAgo(8), null);
        assertEquals(List.of(), decisions("ann"));

        var recent = canary(CanaryStatus.FELL_BACK, daysAgo(7), daysAgo(6), null);
        assertEquals(
                List.of(new AgentDecision(
                        Kind.CANARY_FELL_BACK, "coder", "1.1.0", daysAgo(6), recent.id(), 10, "FAILED_RUNS", null, null, null)),
                decisions("ann"));
    }

    @Test
    void aLaterCanaryOrReleaseOfTheRoleSettlesIt() {
        canary(CanaryStatus.FELL_BACK, daysAgo(4), daysAgo(3), null);
        releases.add(AgentRelease.initial("coder", VERSION, daysAgo(5)));
        releases.add(AgentRelease.initial("tester", VERSION, daysAgo(1)));
        assertEquals(1, decisions("ann").size());

        releases.add(releases.latest("coder").orElseThrow().followedBy(VERSION, "ann", "why", false, daysAgo(2)));
        assertEquals(List.of(), decisions("ann"));

        releases.releases.removeLast();
        assertEquals(1, decisions("ann").size());
        canary(CanaryStatus.WITHDRAWN, daysAgo(2), daysAgo(1), null);
        assertEquals(List.of(), decisions("ann"));
    }

    @Test
    void aVersionWaitsForEveryOperatorButItsPublisherAndTheLongestWaitIsFirst() {
        // Published by ann in 1970.
        versions.versions.add(InMemoryVersions.published("coder", "1.0.1000", VersionApproval.WAITING, "read_file"));
        versions.versions.add(InMemoryVersions.published("coder", "1.0.1001", VersionApproval.APPROVED, "edit_file"));
        versions.versions.add(InMemoryVersions.published("coder", "1.0.1002", VersionApproval.DECLINED, "write_file"));
        canary(CanaryStatus.FELL_BACK, daysAgo(4), daysAgo(3), null);

        assertEquals(List.of(Kind.CANARY_FELL_BACK), decisions("ann").stream().map(AgentDecision::kind).toList());
        var forBob = decisions("bob");
        assertEquals(
                List.of(Kind.VERSION_WAITS, Kind.CANARY_FELL_BACK), forBob.stream().map(AgentDecision::kind).toList());
        assertEquals(
                new AgentDecision(
                        Kind.VERSION_WAITS, "coder", "1.0.1000", Instant.EPOCH, null, null, null, "ann",
                        List.of("read_file"), null),
                forBob.getFirst());
    }

    private void judge() {
        new JudgeCanariesCommandHandler(canaries, CLOCK).handle(new JudgeCanariesCommand());
    }

    private List<AgentDecision> decisions(String user) {
        return new FindAgentDecisionsQueryHandler(canaries, versions, releases, externalTools, servers, CLOCK)
                .handle(new FindAgentDecisionsQuery(user))
                .getResponse();
    }

    private static Instant daysAgo(int days) {
        return NOW.minus(Duration.ofDays(days));
    }

    private AgentCanary canary(CanaryStatus status, Instant started, Instant ended, Instant ready) {
        var fellBack = status == CanaryStatus.FELL_BACK;
        var canary = AgentCanary.createExisting(
                UUID.randomUUID(), "coder", VERSION, List.of("demo"), RULES, BigDecimal.TEN, "ann", started, "why", false,
                status, fellBack ? CanaryLimit.FAILED_RUNS : null,
                ended == null ? null : new CanaryFigures(10, 1, 10, 9, BigDecimal.ONE), fellBack ? null : "ann", ended,
                null, ready);
        canaries.canaries.add(canary);
        return canary;
    }
}
