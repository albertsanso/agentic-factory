package dev.asf.agentexecution.core.application.releaseagentversion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.FakeEvaluations;
import dev.asf.agentexecution.core.InMemoryCanaries;
import dev.asf.agentexecution.core.InMemoryReleases;
import dev.asf.agentexecution.core.InMemoryVersions;
import dev.asf.agentexecution.core.ReleaseRule;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.quality.api.AgentEvaluations.Standing;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReleaseAgentVersionCommandHandlerTest {

    private final InMemoryVersions versions = InMemoryVersions.of("coder", "1.0.0", "1.1.0");

    private final InMemoryReleases releases = new InMemoryReleases();
    private final InMemoryCanaries canaries = new InMemoryCanaries();

    private final FakeEvaluations evaluations = new FakeEvaluations();

    @BeforeEach
    void initialRelease() {
        releases.add(AgentRelease.initial("coder", new AgentVersionNumber(1, 0, 0), Instant.EPOCH));
    }

    @Test
    void releasesANewVersionWithAReasonAsNotEvaluated() {
        assertTrue(release(releases, "1.1.0", "  It is better  ").isSuccess());

        var release = releases.latest("coder").orElseThrow();
        assertEquals("1.1.0", release.version().toString());
        assertEquals("ann", release.releasedBy());
        assertEquals("It is better", release.reason());
        assertFalse(release.evaluated());
        assertEquals(1, release.getEvents().size());
    }

    /** Whatever the evaluation or the reason say; a canary asks the same rule. */
    @Test
    void refusesAVersionThatWaitsOrWasDeclined() {
        versions.versions.add(InMemoryVersions.published("coder", "1.1.1000", VersionApproval.WAITING));
        versions.versions.add(InMemoryVersions.published("coder", "1.1.1001", VersionApproval.DECLINED));
        versions.versions.add(InMemoryVersions.published("coder", "1.1.1002", VersionApproval.APPROVED));
        evaluations.standing = new Standing(true, true, true, null);

        assertEquals(
                "coder@1.1.1000 has tools that are new to its role: it waits for the approval of a second operator",
                release(releases, "1.1.1000", "why").getResponse());
        assertEquals("coder@1.1.1001 was declined by bob", release(releases, "1.1.1001", "why").getResponse());
        assertEquals(1, releases.releases.size());

        assertTrue(release(releases, "1.1.1002", null).isSuccess());
    }

    @Test
    void returnsToAnEarlierVersionWithoutAReason() {
        release(releases, "1.1.0", "Better");

        assertTrue(release(releases, "1.0.0", null).isSuccess());

        assertEquals("1.0.0", releases.latest("coder").orElseThrow().version().toString());
    }

    @Test
    void refusesWithoutAnyChange() {
        for (var refusal : List.of(
                release(releases, "1.2.0", "why"),
                release(releases, "one", "why"),
                release(releases, "1.1.0", null),
                release(releases, "1.1.0", "  "))) {
            assertFalse(refusal.isSuccess());
        }

        assertEquals(1, releases.releases.size());
        assertEquals(
                "coder@1.1.0 was never released and its role has no suite: a reason is needed",
                release(releases, "1.1.0", null).getResponse());
    }

    @Test
    void releasesAVersionOfARoleWithASuiteOnlyIfItPassedAndWhateverTheReason() {
        evaluations.standing = new Standing(true, true, false, "coder@1.1.0 failed against coder@1.0.0");

        var refused = release(releases, "1.1.0", "I like it");

        assertEquals("coder@1.1.0 failed against coder@1.0.0", refused.getResponse());
        assertEquals(1, releases.releases.size());

        evaluations.standing = new Standing(true, true, true, null);
        assertTrue(release(releases, "1.1.0", null).isSuccess());

        var release = releases.latest("coder").orElseThrow();
        assertTrue(release.evaluated());
        assertEquals("1.0.0", evaluations.comparedWith);
    }

    @Test
    void returnsToAReleasedVersionWithoutAskingForAnEvaluation() {
        release(releases, "1.1.0", "Better");
        evaluations.standing = new Standing(true, false, false, "never evaluated");

        assertTrue(release(releases, "1.0.0", null).isSuccess());
    }

    @Test
    void refusesAReleaseThatAnotherCameBefore() {
        var raced = new InMemoryReleases() {
            @Override
            public boolean add(AgentRelease release) {
                return release.sequence() == 1 && super.add(release);
            }
        };
        raced.add(AgentRelease.initial("coder", new AgentVersionNumber(1, 0, 0), Instant.EPOCH));

        var response = release(raced, "1.1.0", "why");

        assertFalse(response.isSuccess());
        assertTrue(response.getResponse().toString().contains("came first"));
        assertEquals(1, raced.releases.size());
    }

    @Test
    void theReleaseOfTheVersionOfACanaryEndsItAndThatOfAnotherDoesNot() {
        var canary = AgentCanary.start(
                "coder", new AgentVersionNumber(1, 1, 0), List.of("demo"), new CanaryRules(10, 40, 30),
                BigDecimal.ONE, "bob", "why", false, Instant.EPOCH);
        canaries.add(canary);

        assertTrue(release(releases, "1.0.0", null).isSuccess());
        assertEquals(CanaryStatus.RUNNING, canary.status());

        assertTrue(release(releases, "1.1.0", "It went well").isSuccess());
        assertEquals(CanaryStatus.RELEASED, canary.status());
        assertEquals("ann", canary.endedBy());
    }

    private DomainCommandResponse release(InMemoryReleases releases, String version, String reason) {
        return new ReleaseAgentVersionCommandHandler(
                        new ReleaseRule(versions, releases, evaluations), releases, canaries, Clock.systemUTC())
                .handle(new ReleaseAgentVersionCommand("coder", version, "ann", reason));
    }
}
