package dev.asf.agentexecution.core.application.startcanary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.CanaryRejection;
import dev.asf.agentexecution.core.InMemoryCanaries;
import dev.asf.agentexecution.core.InMemoryReleases;
import dev.asf.agentexecution.core.ReleaseRule;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.quality.api.AgentEvaluations.Standing;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StartCanaryCommandHandlerTest {

    private static final BigDecimal LIMIT = new BigDecimal("2.50");
    private static final CanaryRules RULES = new CanaryRules(10, 40, 30);

    private final AgentVersionRepository versions = new AgentVersionRepository() {
        @Override
        public Optional<AgentVersion> find(String role, AgentVersionNumber number) {
            return List.of("1.0.0", "1.1.0", "1.2.0").contains(number.toString())
                    ? Optional.of(new AgentVersion(
                            role, number, "claude", "high", "You work.", List.of(), 1, List.of(), "hash"))
                    : Optional.empty();
        }

        @Override
        public void add(List<AgentVersion> added) {
            throw new AssertionError("A canary publishes nothing");
        }

        @Override
        public List<AgentVersion> all() {
            return List.of();
        }
    };

    private final InMemoryReleases releases = new InMemoryReleases();
    private final InMemoryCanaries canaries = new InMemoryCanaries();
    private Standing standing = new Standing(false, false, false, null);
    private boolean reachable = true;

    private final SandboxApi sandboxes = (SandboxApi) Proxy.newProxyInstance(
            SandboxApi.class.getClassLoader(), new Class<?>[] {SandboxApi.class}, (_, method, _) -> {
                assertEquals("repositories", method.getName());
                if (!reachable) {
                    throw new SandboxException(SandboxException.Reason.UNAVAILABLE, "no answer");
                }
                return List.of("api", "demo");
            });

    @BeforeEach
    void initialRelease() {
        releases.add(AgentRelease.initial("coder", new AgentVersionNumber(1, 0, 0), Instant.EPOCH));
    }

    @Test
    void startsWithAReasonForARoleWithoutASuiteAsNotEvaluated() {
        var response = start("1.1.0", LIMIT, "  It reads better ", "demo", "api", "demo");

        assertTrue(response.isSuccess());
        var canary = canaries.running("coder").orElseThrow();
        assertEquals(canary.id(), response.getResponse());
        assertEquals("1.1.0", canary.version().toString());
        assertEquals(List.of("api", "demo"), canary.repositories());
        assertEquals(RULES, canary.rules());
        assertEquals(LIMIT, canary.limitUsd());
        assertEquals("ann", canary.startedBy());
        assertEquals("It reads better", canary.reason());
        assertFalse(canary.evaluated());
    }

    @Test
    void startsAnEvaluatedVersionWithoutAReason() {
        standing = new Standing(true, true, true, null);

        assertTrue(start("1.1.0", LIMIT, null, "demo").isSuccess());
        assertTrue(canaries.running("coder").orElseThrow().evaluated());
    }

    @Test
    void startsAVersionThatWasReleasedBefore() {
        releases.add(releases.latest("coder").orElseThrow()
                .followedBy(new AgentVersionNumber(1, 1, 0), "ann", "why", false, Instant.EPOCH));
        standing = new Standing(true, false, false, "never evaluated");

        assertTrue(start("1.0.0", LIMIT, null, "demo").isSuccess());
    }

    @Test
    void refusesWhatCouldNotBeReleased() {
        assertRefused("a reason is needed", start("1.1.0", LIMIT, " ", "demo"));
        assertRefused("There is no published version coder@9.9.9", start("9.9.9", LIMIT, "why", "demo"));
        assertRefused("'one' is not a version", start("one", LIMIT, "why", "demo"));

        standing = new Standing(true, false, false, "coder@1.1.0 was not evaluated");
        assertRefused("coder@1.1.0 was not evaluated", start("1.1.0", LIMIT, "I like it", "demo"));
        standing = new Standing(true, true, false, "coder@1.1.0 failed against coder@1.0.0");
        assertRefused("failed against coder@1.0.0", start("1.1.0", LIMIT, "I like it", "demo"));

        assertEquals(List.of(), canaries.canaries);
    }

    @Test
    void refusesTheReleasedVersion() {
        assertRefused("coder@1.0.0 is the released version", start("1.0.0", LIMIT, "why", "demo"));
    }

    @Test
    void refusesUnknownRepositoriesByName() {
        assertRefused("not configured: mobile, web", start("1.1.0", LIMIT, "why", "web", "demo", "mobile"));

        reachable = false;
        assertEquals(new CanaryRejection.Unavailable(), start("1.1.0", LIMIT, "why", "demo").getResponse());
        assertEquals(List.of(), canaries.canaries);
    }

    @Test
    void refusesARequestWithoutARepositoryOrAnAmount() {
        assertInvalid("repositories", start("1.1.0", LIMIT, "why"));
        assertInvalid("repositories", start("1.1.0", LIMIT, "why", " ", null));
        assertInvalid("limitUsd", start("1.1.0", null, "why", "demo"));
        assertInvalid("limitUsd", start("1.1.0", BigDecimal.ZERO, "why", "demo"));
        assertInvalid("limitUsd", start("1.1.0", new BigDecimal("-1"), "why", "demo"));
        assertEquals(List.of(), canaries.canaries);
    }

    @Test
    void refusesASecondCanaryAndNamesTheRunningOne() {
        start("1.1.0", LIMIT, "why", "demo");

        assertRefused("a running canary already: coder@1.1.0", start("1.2.0", LIMIT, "why", "api"));
        assertEquals(1, canaries.canaries.size());
    }

    @Test
    void refusesACanaryThatAnotherCameBefore() {
        var raced = new InMemoryCanaries() {
            private boolean asked;

            @Override
            public Optional<AgentCanary> running(String role) {
                var before = !asked;
                asked = true;
                return before ? Optional.empty() : super.running(role);
            }

            @Override
            public boolean add(AgentCanary canary) {
                canaries.add(AgentCanary.start(
                        "coder", new AgentVersionNumber(1, 2, 0), List.of("api"), RULES, LIMIT, "bob", "why", false,
                        Instant.EPOCH));
                return false;
            }
        };

        assertRefused("coder@1.2.0", start(raced, "1.1.0", LIMIT, "why", "demo"));
    }

    private static void assertRefused(String reason, DomainCommandResponse response) {
        assertFalse(response.isSuccess());
        var refused = (CanaryRejection.Refused) response.getResponse();
        assertTrue(refused.reason().contains(reason), refused.reason());
    }

    private static void assertInvalid(String reason, DomainCommandResponse response) {
        assertFalse(response.isSuccess());
        var invalid = (CanaryRejection.Invalid) response.getResponse();
        assertTrue(invalid.reason().contains(reason), invalid.reason());
    }

    private DomainCommandResponse start(String version, BigDecimal limitUsd, String reason, String... repositories) {
        return start(canaries, version, limitUsd, reason, repositories);
    }

    private DomainCommandResponse start(
            InMemoryCanaries stored, String version, BigDecimal limitUsd, String reason, String... repositories) {
        return new StartCanaryCommandHandler(
                        stored,
                        new ReleaseRule(versions, releases, (_, _, _) -> standing),
                        sandboxes,
                        RULES,
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .handle(new StartCanaryCommand(
                        "coder", version, Arrays.asList(repositories), limitUsd, "ann", reason));
    }
}
