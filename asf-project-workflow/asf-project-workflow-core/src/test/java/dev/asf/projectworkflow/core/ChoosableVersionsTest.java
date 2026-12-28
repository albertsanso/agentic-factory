package dev.asf.projectworkflow.core;

import static dev.asf.projectworkflow.core.ProjectFixtures.proposal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.ProjectFixtures.Factory;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ChoosableVersionsTest {

    private static final WorkflowRef PORTAL = new WorkflowRef("plain", "1.0.1000");

    private final Factory factory = new Factory();

    private WorkflowDefinition publish(String retiredBy) {
        var definition = new WorkflowDefinition(PORTAL, List.of(new Stage("implement", "reviewer")));
        factory.published.add(definition);
        factory.publications.publications.put(PORTAL, new WorkflowPublication(
                PORTAL, factory.plain.ref(), "Ours", "For us.", "olga", Instant.EPOCH, "why",
                new WorkflowDifference(List.of(), List.of()),
                retiredBy, retiredBy == null ? null : Instant.EPOCH, retiredBy == null ? null : "why"));
        return definition;
    }

    @Test
    void offersAVersionFromThePortal() {
        var definition = publish(null);
        var versions = factory.versions();

        assertEquals(Optional.of(definition), versions.find(PORTAL));
        assertTrue(versions.all().contains(definition));
        assertEquals(Optional.of(PORTAL), versions.newer(factory.plain));
        assertEquals("Ours", versions.description(PORTAL).orElseThrow().title());
        assertEquals(Optional.empty(), versions.refusal(PORTAL));
    }

    @Test
    void refusesARetiredOneWithThatReason() {
        publish("olga");
        var versions = factory.versions();

        assertEquals(Optional.empty(), versions.find(PORTAL));
        assertEquals(Optional.of("plain@1.0.1000 was retired"), versions.refusal(PORTAL));
        assertEquals(Optional.empty(), versions.newer(factory.plain));
        var findings = factory.checks().checkNew("shop", proposal().with(p -> p.workflow = PORTAL.toString()).build());
        assertTrue(findings.problems().stream().anyMatch(p -> p.message().equals("plain@1.0.1000 was retired")));
    }

    @Test
    void refusesOneWhoseRoleIsGone() {
        publish(null);
        factory.agents = Set.of("analyst", "coder", "tester");
        var versions = factory.versions();

        assertEquals(Optional.empty(), versions.find(PORTAL));
        assertEquals(
                Optional.of("The configured agents no longer fit plain@1.0.1000 "
                        + "(Stage 'implement' names the unknown agent role 'reviewer')"),
                versions.refusal(PORTAL));
    }

    @Test
    void saysThatTheFileOfAVersionIsGone() {
        assertEquals(Optional.of("The file of boxed@1.0.0 is gone"),
                factory.versions().refusal(factory.boxed.ref()));
    }
}
