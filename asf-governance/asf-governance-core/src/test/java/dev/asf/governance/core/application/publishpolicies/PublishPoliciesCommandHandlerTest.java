package dev.asf.governance.core.application.publishpolicies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.core.PathRulesEngine;
import dev.asf.governance.core.Policies;
import dev.asf.governance.core.application.InMemoryPolicies;
import dev.asf.governance.core.domain.event.PolicyActivatedEvent;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyActivation;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

class PublishPoliciesCommandHandlerTest {

    private final InMemoryPolicies policies = new InMemoryPolicies();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void theFirstStartActivatesTheHighestVersionAsTheSystem() {
        assertTrue(publish(Policies.valid("1.9.0"), Policies.valid("1.10.0"), Policies.valid("1.0.0")).isSuccess());

        var activation = policies.latestActivation().orElseThrow();
        assertEquals("1.10.0", activation.version().toString());
        assertEquals(PolicyActivation.SYSTEM, activation.actor());
        var event = (PolicyActivatedEvent) policies.events.getFirst();
        assertEquals("1.10.0", event.version());
        assertEquals(null, event.previous());
    }

    @Test
    void aHigherVersionLaterIsPublishedAndNotActive() {
        publish(Policies.valid("1.0.0"));
        publish(Policies.valid("1.0.0"), Policies.valid("1.1.0"));

        assertEquals(2, policies.all().size());
        assertEquals("1.0.0", policies.active().orElseThrow().version().toString());
        assertEquals(1, policies.activations().size());
    }

    @Test
    void publishesAllNewVersionsOrNone() {
        var hole = Policies.withApprovals(Policies.valid("1.1.0"));

        var response = publish(Policies.valid("1.0.0"), hole);

        assertFalse(response.isSuccess());
        assertTrue(response.getResponse().toString().startsWith("/policies: Policy 1.1.0 must require"));
        assertTrue(policies.all().isEmpty());
        assertTrue(policies.activations().isEmpty());
    }

    @Test
    void refusesChangedContentOfAPublishedVersionAlsoOfItsExamples() {
        var published = Policies.valid("1.0.0");
        publish(published);

        for (var changed : List.of(
                Policies.withDefault(published, 1),
                Policies.withApprovals(published, "security", 3),
                Policies.withExamples(published, Policies.example("docs", 0, List.of("a.md"))))) {
            var response = publish(changed);

            assertFalse(response.isSuccess());
            assertTrue(response.getResponse().toString().contains("Policy 1.0.0 is published with other content"));
        }
        assertEquals(published, policies.active().orElseThrow().policy());
    }

    /** As one from before a release that added to the mandatory rules. */
    @Test
    void aPublishedVersionIsNotCheckedAgainAndStaysWithoutItsFolder() {
        var old = Policies.withApprovals(Policies.valid("1.0.0"));
        policies.add(List.of(old), clock.instant());

        assertTrue(publish(old).isSuccess());
        assertTrue(publish().isSuccess());

        assertEquals("1.0.0", policies.active().orElseThrow().version().toString());
    }

    @Test
    void withoutAnyVersionItNamesTheDirectory() {
        var response = publish();

        assertFalse(response.isSuccess());
        assertTrue(response.getResponse().toString().startsWith("/policies: There is no policy version"));
    }

    private DomainCommandResponse publish(Policy... declared) {
        return new PublishPoliciesCommandHandler(policies, new PathRulesEngine(), clock)
                .handle(new PublishPoliciesCommand(List.of(declared), "/policies"));
    }
}
