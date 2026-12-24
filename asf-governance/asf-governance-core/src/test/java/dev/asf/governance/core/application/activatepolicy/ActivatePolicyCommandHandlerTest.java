package dev.asf.governance.core.application.activatepolicy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.core.Policies;
import dev.asf.governance.core.PolicyRefusal;
import dev.asf.governance.core.PolicyRejection;
import dev.asf.governance.core.application.FakeProjects;
import dev.asf.governance.core.application.InMemoryPolicies;
import dev.asf.governance.core.domain.event.PolicyActivatedEvent;
import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ActivatePolicyCommandHandlerTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC);
    private final FakeProjects projects = new FakeProjects();
    /** Runs before the next activation is stored. */
    private Runnable meanwhile = () -> {};

    private final InMemoryPolicies policies = new InMemoryPolicies() {
        @Override
        public boolean add(PolicyActivation activation) {
            var first = meanwhile;
            meanwhile = () -> {};
            first.run();
            return super.add(activation);
        }
    };

    @BeforeEach
    void published() {
        policies.add(
                List.of(
                        Policies.valid("1.0.0"),
                        Policies.withDefault(Policies.valid("1.1.0"), 3),
                        // Published before a release that demands more.
                        Policies.withApprovals(Policies.valid("1.2.0"))),
                clock.instant());
        policies.add(PolicyActivation.initial(PolicyVersion.parse("1.0.0"), clock.instant()));
        policies.events.clear();
    }

    @Test
    void aSecurityApproverActivatesAVersionAndGoesBackToTheEarlierOne() {
        assertEquals("1.1.0", activate("1.1.0", "1.0.0", " Stricter ", "guard"));
        assertEquals("1.1.0", active());
        assertEquals("1.0.0", activate("1.0.0", "1.1.0", "Too strict", "guard"));

        assertEquals("1.0.0", active());
        var latest = policies.latestActivation().orElseThrow();
        assertEquals(3, latest.sequence());
        assertEquals("1.1.0", latest.previous().toString());
        assertEquals("guard", latest.actor());
        assertEquals("Stricter", policies.activations().get(1).reason());
        var event = (PolicyActivatedEvent) policies.events.getFirst();
        assertEquals(List.of("1.1.0", "1.0.0", "guard"), List.of(event.version(), event.previous(), event.actor()));
        assertEquals(2, policies.events.size());
    }

    @Test
    void refusesWhoIsNoSecurityApproverBeforeAnythingElse() {
        assertEquals(PolicyRejection.NOT_A_SECURITY_APPROVER, refused("1.1.0", "1.0.0", "Because", "owner"));
        assertEquals(PolicyRejection.NOT_A_SECURITY_APPROVER, refused("9.9.9", "1.0.0", null, "ops"));
    }

    @Test
    void refusesWhatCannotBeActivated() {
        assertEquals(PolicyRejection.NO_REASON, refused("1.1.0", "1.0.0", "  ", "guard"));
        assertEquals(PolicyRejection.UNKNOWN_VERSION, refused("9.9.9", "1.0.0", "Because", "guard"));
        assertEquals(PolicyRejection.UNKNOWN_VERSION, refused("latest", "1.0.0", "Because", "guard"));
        assertEquals(PolicyRejection.NOT_THE_ACTIVE_VERSION, refused("1.0.0", "1.1.0", "Because", "guard"));
        assertEquals(PolicyRejection.ALREADY_ACTIVE, refused("1.0.0", "1.0.0", "Because", "guard"));
        assertEquals(PolicyRejection.MANDATORY_RULE_BROKEN, refused("1.2.0", "1.0.0", "Because", "guard"));
    }

    @Test
    void refusesAVersionThatLacksTheClassOfAProjectAndNamesIt() {
        policies.add(
                List.of(Policies.withClasses(Policies.valid("1.3.0"), Policies.riskClass("low"))), clock.instant());
        projects.classesInUse = Set.of("low", "high");

        assertEquals(PolicyRejection.CLASS_IN_USE_MISSING, refused("1.3.0", "1.0.0", "Because", "guard"));
        assertTrue(((PolicyRefusal) push("1.3.0", "1.0.0", "Because", "guard")).message().endsWith(": high"));

        projects.classesInUse = Set.of("low");
        assertEquals("1.3.0", activate("1.3.0", "1.0.0", "Classes", "guard"));
    }

    @Test
    void saysWhichVersionIsActiveWhenTheComparisonIsOutdated() {
        activate("1.1.0", "1.0.0", "Stricter", "guard");

        var refusal = (PolicyRefusal) push("1.1.0", "1.0.0", "Because", "guard");

        assertEquals(PolicyRejection.NOT_THE_ACTIVE_VERSION, refusal.rejection());
        assertTrue(refusal.message().contains("The active policy version is 1.1.0"));
    }

    @Test
    void ofTwoActivationsAtOnceOneIsRefused() {
        meanwhile = () -> assertEquals("1.1.0", activate("1.1.0", "1.0.0", "First", "guard"));

        var refusal = (PolicyRefusal) push("1.1.0", "1.0.0", "Second", "guard");

        assertEquals(PolicyRejection.NOT_THE_ACTIVE_VERSION, refusal.rejection());
        assertTrue(refusal.message().contains("policy version 1.1.0 is active"));
        assertEquals("First", policies.latestActivation().orElseThrow().reason());
        assertEquals(1, policies.events.size());
    }

    private PolicyRejection refused(String version, String against, String reason, String actor) {
        var rejection = ((PolicyRefusal) push(version, against, reason, actor)).rejection();
        assertEquals("1.0.0", active());
        assertTrue(policies.events.isEmpty());
        return rejection;
    }

    private String activate(String version, String against, String reason, String actor) {
        return (String) push(version, against, reason, actor);
    }

    private Object push(String version, String against, String reason, String actor) {
        return new ActivatePolicyCommandHandler(
                        policies,
                        approvers(),
                        projects,
                        clock)
                .handle(new ActivatePolicyCommand(version, against, reason, actor))
                .getResponse();
    }

    /** Here only what the users file says counts, whatever projects assign. */
    private static Approvers approvers() {
        return new Approvers() {
            @Override
            public Set<String> rolesOf(String user) {
                return switch (user) {
                    case "guard" -> Set.of("security");
                    case "owner" -> Set.of("code-owner");
                    default -> Set.of();
                };
            }

            @Override
            public Set<String> rolesOf(String user, WorkItemId workItem) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private String active() {
        return policies.active().orElseThrow().version().toString();
    }
}
