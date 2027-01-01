package dev.asf.projectworkflow.core.domain.model;

import static dev.asf.projectworkflow.core.ProjectFixtures.PAYMENTS;
import static dev.asf.projectworkflow.core.ProjectFixtures.SIMPLE;
import static dev.asf.projectworkflow.core.ProjectFixtures.settings;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.core.domain.event.ProjectChangedEvent;
import dev.asf.projectworkflow.core.domain.event.ProjectSetUpEvent;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProjectTest {

    @Test
    void aNewProjectSaysWhatItConsistsOf() {
        var project = Project.createNew(PAYMENTS, settings("api", "app"), "olga");

        var event = assertInstanceOf(ProjectSetUpEvent.class, project.getEvents().iterator().next());
        assertEquals("payments", event.project());
        assertEquals("olga", event.actor());
        assertTrue(event.changes().contains(new ProjectChange("repositories", null, "api, app")));
        assertTrue(event.changes().contains(new ProjectChange("approvers", null, "code-owner: bob")));
        // Nothing is said about what is not set.
        assertTrue(event.changes().stream().noneMatch(change -> change.setting().equals("approvals")));
    }

    @Test
    void aChangeNamesOnlyWhatDiffers() {
        var project = Project.createExisting(PAYMENTS, settings("api"), 4);
        project.change(settings("api"), "olga");
        assertTrue(project.getEvents().isEmpty());

        project.change(
                new ProjectSettings(
                        "Payments", "low", SIMPLE, Set.of("api"), Set.of("ann", "bob"),
                        Map.of("code-owner", Set.of("bob")), Map.of("security", new RiskTier(2)),
                        new ProjectBudget(new BigDecimal("12.50"), null)),
                "olga");

        var event = assertInstanceOf(ProjectChangedEvent.class, project.getEvents().iterator().next());
        assertEquals(
                List.of(
                        new ProjectChange("riskClass", "high", "low"),
                        new ProjectChange("approvals", null, "security from tier 2"),
                        new ProjectChange("workItemBudgetUsd", null, "12.5")),
                event.changes());
        assertEquals(4, project.revision());
    }

    @Test
    void automaticMergingHasLimitsAndIsRecorded() {
        for (var tier : List.of(-1, 2)) {
            assertThrows(IllegalArgumentException.class, () -> new AutomaticMerge(tier, 100));
        }
        for (var share : List.of(0, 101)) {
            assertThrows(IllegalArgumentException.class, () -> new AutomaticMerge(0, share));
        }
        var project = Project.createExisting(PAYMENTS, settings("api"), 4);

        project.change(settings("api").withAutomaticMerge(new AutomaticMerge(1, 100)), "olga");

        var event = assertInstanceOf(ProjectChangedEvent.class, project.getEvents().iterator().next());
        assertEquals(
                List.of(new ProjectChange("automaticMerge", null, "up to tier 1, 100 % reviewed")), event.changes());
    }

    @Test
    void refusesKeysThatAreNoKeysAndTheOneOfTheDefaultProject() {
        for (var key : List.of("", "Payments", "a b", "-a", "a-", "a--b", "1a", "a/b", "a".repeat(41))) {
            assertThrows(IllegalArgumentException.class, () -> new ProjectKey(key), key);
        }
        assertEquals("a".repeat(40), new ProjectKey("a".repeat(40)).value());
        assertThrows(
                IllegalArgumentException.class,
                () -> Project.createNew(new ProjectKey("default"), settings("api"), "olga"));
    }

    @Test
    void refusesSettingsThatContradictThemselves() {
        assertRefused("must be a member", Set.of("ann"), Map.of("code-owner", Set.of("bob")), Map.of());
        assertRefused("requester", Set.of("ann"), Map.of("requester", Set.of("ann")), Map.of());
        assertRefused("not an approver role", Set.of("ann"), Map.of("Code Owner", Set.of("ann")), Map.of());
        assertRefused("tier 0", Set.of("ann"), Map.of(), Map.of("security", RiskTier.LOWEST));
        assertThrows(IllegalArgumentException.class, () -> new ProjectBudget(BigDecimal.ZERO, null));
    }

    private static void assertRefused(
            String reason, Set<String> members, Map<String, Set<String>> approvers, Map<String, RiskTier> approvals) {
        var e = assertThrows(IllegalArgumentException.class, () -> new ProjectSettings(
                "Payments", "high", SIMPLE, Set.of(), members, approvers, approvals, ProjectBudget.DEFAULTS));
        assertTrue(e.getMessage().contains(reason), e.getMessage());
    }
}
