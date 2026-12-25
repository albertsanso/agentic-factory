package dev.asf.agentexecution.core.application.releaseagentversion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.InMemoryCanaries;
import dev.asf.agentexecution.core.InMemoryReleases;
import dev.asf.agentexecution.core.ReleaseRule;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.quality.api.AgentEvaluations;
import dev.asf.quality.api.AgentEvaluations.Standing;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReleaseAgentVersionCommandHandlerTest {

    private static final List<String> PUBLISHED = List.of("1.0.0", "1.1.0");

    private final AgentVersionRepository versions = new AgentVersionRepository() {
        @Override
        public Optional<AgentVersion> find(String role, AgentVersionNumber number) {
            return role.equals("coder") && PUBLISHED.contains(number.toString())
                    ? Optional.of(new AgentVersion(
                            role, number, "claude", "high", "You code.", List.of(), 1, List.of(), "hash"))
                    : Optional.empty();
        }

        @Override
        public void add(List<AgentVersion> added) {
            throw new AssertionError("A release publishes nothing");
        }

        @Override
        public List<AgentVersion> all() {
            return List.of();
        }
    };

    private final InMemoryReleases releases = new InMemoryReleases();
    private final InMemoryCanaries canaries = new InMemoryCanaries();

    /** Without a suite unless a test sets one. */
    private Standing standing = new Standing(false, false, false, null);

    private String comparedWith;

    private final AgentEvaluations evaluations = (role, version, released) -> {
        comparedWith = released;
        return standing;
    };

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
        standing = new Standing(true, true, false, "coder@1.1.0 failed against coder@1.0.0");

        var refused = release(releases, "1.1.0", "I like it");

        assertEquals("coder@1.1.0 failed against coder@1.0.0", refused.getResponse());
        assertEquals(1, releases.releases.size());

        standing = new Standing(true, true, true, null);
        assertTrue(release(releases, "1.1.0", null).isSuccess());

        var release = releases.latest("coder").orElseThrow();
        assertTrue(release.evaluated());
        assertEquals("1.0.0", comparedWith);
    }

    @Test
    void returnsToAReleasedVersionWithoutAskingForAnEvaluation() {
        release(releases, "1.1.0", "Better");
        standing = new Standing(true, false, false, "never evaluated");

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
