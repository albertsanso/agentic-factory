package dev.asf.workmanagement.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.workmanagement.core.Backlog;
import dev.asf.workmanagement.core.FakePlanning;
import dev.asf.workmanagement.core.PlanningRefusal.Reason;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementRules;
import dev.asf.workmanagement.core.domain.event.RequirementArrangedEvent;
import dev.asf.workmanagement.core.domain.event.RequirementSplitEvent;
import dev.asf.workmanagement.core.domain.event.RequirementWrittenEvent;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class RequirementTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
    private static final AcceptanceCriterion ONE = new AcceptanceCriterion("AC-1", "Halves round up");
    private static final AcceptanceCriterion TWO = new AcceptanceCriterion("AC-2", "Negative totals too");

    @Test
    void keepsEveryVersionAndRefusesAnOutdatedOne() {
        var requirement = story(content("Round", List.of(), ONE));
        requirement.write(1, content("Round totals", List.of(), ONE, TWO), "bob", NOW);

        assertEquals(List.of("Round", "Round totals"),
                requirement.versions().stream().map(v -> v.content().title()).toList());
        assertEquals("bob", requirement.latest().author());
        assertEquals(2, requirement.revision());
        var refused = refused(Reason.CONFLICT, () -> requirement.write(1, content("Mine", List.of(), ONE), "ann", NOW));
        assertTrue(refused.message().contains("Version 2 is the latest"));
        assertEquals("Round totals", requirement.latest().content().title());

        requirement.write(2, content("Round totals", List.of(), ONE, TWO), "ann", NOW);
        assertEquals(2, requirement.versions().size(), "the same content is no new version");
        assertEquals(2, requirement.getEvents().stream().filter(RequirementWrittenEvent.class::isInstance).count());
    }

    @Test
    void aCriterionHasAnIdOfItsOwn() {
        var refused = refused(Reason.INVALID,
                () -> content("Round", List.of(), ONE, new AcceptanceCriterion("AC-1", "Another")));
        assertEquals("AC-1", refused.subject());
        refused(Reason.INVALID, () -> new AcceptanceCriterion("no id", "text"));
        refused(Reason.INVALID, () -> new AcceptanceCriterion("AC-1", " "));
    }

    @Test
    void aTitleIsOneLine() {
        refused(Reason.INVALID, () -> content(" ", List.of()));
        refused(Reason.INVALID, () -> content("One\nTwo", List.of()));
    }

    @Test
    void anEpicHasNoRepositoryNoDependenciesNoParentAndNoSplit() {
        assertEquals("repository", refused(Reason.INVALID, () -> epic(content("Shop", List.of()))).subject());
        assertEquals("dependsOn", refused(Reason.INVALID,
                () -> epic(new RequirementContent("Shop", "", null, List.of(2), List.of()))).subject());
        var epic = epic(new RequirementContent("Shop", "", null, List.of(), List.of(ONE)));
        assertEquals("parent", refused(Reason.INVALID, () -> epic.arrange(1, null, "ann", 3, "ann")).subject());
        refused(Reason.INVALID, () -> epic.split(1, 1, List.of(slice("S1", List.of("AC-1"))), List.of("AC-1"), false, "ann"));
    }

    @Test
    void priorityOwnerAndEpicChangeWithoutANewVersion() {
        var requirement = story(content("Round", List.of(), ONE));
        requirement.arrange(1, 5, "bob", 7, "ann");

        assertEquals(1, requirement.latest().number());
        assertEquals(5, requirement.priority());
        assertEquals("bob", requirement.owner());
        assertEquals(7, requirement.parent());
        var event = (RequirementArrangedEvent) requirement.getEvents().getLast();
        assertNull(event.priorityFrom());
        assertEquals(5, event.priorityTo());

        refused(Reason.CONFLICT, () -> requirement.arrange(1, 1, "bob", 7, "ann"));
        refused(Reason.INVALID, () -> requirement.arrange(2, 0, "bob", 7, "ann"));
        requirement.arrange(2, 5, "bob", 7, "ann");
        assertEquals(2, requirement.revision(), "the same values change nothing");
    }

    @Test
    void refusesASplitThatCannotBeCarriedOut() {
        var requirement = story(content("Round", List.of(), ONE, TWO));
        assertEquals("AC-2", refusedSplit(requirement, slice("S1", List.of("AC-1"))).subject());
        assertEquals("AC-9", refusedSplit(requirement, slice("S1", List.of("AC-1", "AC-2", "AC-9"))).subject());
        assertTrue(refusedSplit(
                        requirement,
                        slice("S1", List.of("AC-1"), "S2"),
                        slice("S2", List.of("AC-2"), "S1"))
                .message().contains("wait for each other: S1, S2"));
        refusedSplit(requirement, slice("S1", List.of("AC-1", "AC-2"), "S1"));
        refusedSplit(requirement, slice("S1", List.of("AC-1", "AC-2"), "S7"));
        refusedSplit(requirement, slice("S1", List.of("AC-1")), slice("S1", List.of("AC-2")));
        refusedSplit(requirement, slice("S1", List.of("AC-1", "AC-2")), slice("S2", List.of()));
        refusedSplit(requirement);
        var eleven = java.util.stream.IntStream.rangeClosed(1, 11)
                .mapToObj(i -> slice("S" + i, List.of("AC-1", "AC-2")))
                .toArray(Slice[]::new);
        assertTrue(refusedSplit(requirement, eleven).message().contains("1 to 10"));
        assertNull(requirement.latest().split());

        requirement.split(1, 1, List.of(slice("S1", List.of("AC-1")), slice("S2", List.of("AC-2"), "S1")),
                List.of("AC-1", "AC-2"), false, "ann");
        assertEquals("ann", requirement.latest().split().author());
        assertEquals(2, ((RequirementSplitEvent) requirement.getEvents().getLast()).slices());
    }

    @Test
    void aSplitMayLeaveOutWhatIsCoveredAndNotChangeOnceWorkStarted() {
        var requirement = story(content("Round", List.of(), ONE, TWO));
        requirement.split(1, 1, List.of(slice("S1", List.of("AC-2"))), List.of("AC-2"), false, "ann");
        assertEquals(1, requirement.latest().split().slices().size());

        refused(Reason.CONFLICT, () -> requirement.split(
                1, 2, List.of(slice("S1", List.of("AC-1", "AC-2"))), List.of(), true, "ann"));
        requirement.start(1, "ann");
        refused(Reason.CONFLICT, () -> requirement.split(
                1, 3, List.of(slice("S1", List.of("AC-1", "AC-2"))), List.of(), false, "ann"));
        // A new version is not split yet.
        requirement.write(1, content("Round more", List.of(), ONE), "ann", NOW);
        assertNull(requirement.latest().split());
    }

    @Test
    void requirementsDoNotDependOnEachOtherInACircle() {
        var planning = new FakePlanning();
        var rules = new RequirementRules(planning.projects());
        var first = requirement(1, content("One", List.of(3)));
        var second = requirement(2, content("Two", List.of(1)));
        var third = requirement(3, content("Three", List.of()));
        var epic = Requirement.createNew("shop", 4, RequirementLevel.EPIC, null, null, "ann",
                new RequirementContent("Epic", "", null, List.of(), List.of()), "ann", NOW);
        var backlog = new Backlog(List.of(first, second, third, epic), List.of(), Set.of());

        assertTrue(refused(Reason.INVALID, () -> rules.checkContent("shop", 3, content("Three", List.of(2)), backlog))
                .message().contains("depend on each other: 1, 3, 2"));
        rules.checkContent("shop", 3, content("Three", List.of()), backlog);
        rules.checkContent("shop", null, content("New", List.of(1, 2, 3)), backlog);
        refused(Reason.INVALID, () -> rules.checkContent("shop", null, content("New", List.of(9)), backlog));
        refused(Reason.INVALID, () -> rules.checkContent("shop", null, content("New", List.of(4)), backlog));
        assertEquals("repository", refused(Reason.INVALID, () -> rules.checkContent("shop", null,
                new RequirementContent("New", "", "elsewhere", List.of(), List.of()), backlog)).subject());
        refused(Reason.INVALID, () -> requirement(5, content("Self", List.of(5))));
        refused(Reason.INVALID, () -> rules.checkParent(1, backlog));
        rules.checkParent(4, backlog);
        assertEquals("owner", refused(Reason.INVALID, () -> rules.checkOwner("shop", "auditor")).subject());
    }

    @Test
    void findsACircleAndNoneWhereTwoPathsMeet() {
        assertEquals(Optional.empty(),
                Circle.in(Map.of("a", List.of("b", "c"), "b", List.of("d"), "c", List.of("d"), "d", List.of())));
        assertEquals(Optional.of(List.of("b", "c")),
                Circle.in(Map.of("a", List.of("b"), "b", List.of("c"), "c", List.of("b"))));
    }

    private static dev.asf.workmanagement.core.PlanningRefusal refusedSplit(Requirement requirement, Slice... slices) {
        return refused(Reason.INVALID, () -> requirement.split(
                1, 1, List.of(slices), List.of("AC-1", "AC-2"), false, "ann"));
    }

    private static dev.asf.workmanagement.core.PlanningRefusal refused(Reason reason, Executable action) {
        var refusal = assertThrows(PlanningRefusedException.class, action).refusal();
        assertEquals(reason, refusal.reason());
        return refusal;
    }

    private static Slice slice(String id, List<String> criteria, String... dependsOn) {
        return new Slice(id, "Do " + id, "", criteria, List.of(dependsOn));
    }

    private static RequirementContent content(String title, List<Integer> dependsOn, AcceptanceCriterion... criteria) {
        return new RequirementContent(title, "", "api", dependsOn, List.of(criteria));
    }

    private static Requirement requirement(int number, RequirementContent content) {
        return Requirement.createNew("shop", number, RequirementLevel.STORY, null, null, "ann", content, "ann", NOW);
    }

    private static Requirement story(RequirementContent content) {
        return requirement(1, content);
    }

    private static Requirement epic(RequirementContent content) {
        return Requirement.createNew("shop", 1, RequirementLevel.EPIC, null, null, "ann", content, "ann", NOW);
    }
}
