package dev.asf.projectworkflow.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Exit;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.IterationRules;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.ReleaseRules;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference.SettingChange;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class ControlDifferenceTest {

    private static final Set<String> KEEPING = Set.of("coder", "tester");

    private static final Stage SPECIFY = new Stage(
            "specify", "analyst", null, new Gate("specify", Map.of("requester", RiskTier.LOWEST)));
    private static final Stage IMPLEMENT = new Stage("implement", "coder");
    private static final Stage TEST = test(List.of("secrets", "tests"), "high", 80);
    private static final Stage REVIEW = review(2);

    private static final IterationRules RULES =
            new IterationRules(true, List.of("product-owner"), List.of("product-owner"));

    private static Stage test(List<String> checks, String failOn, Integer coverage) {
        return new Stage(
                "test", "tester", new Rework("implement", 3), null, new Exit(checks, failOn, coverage));
    }

    private static Stage review(int tier) {
        return new Stage(
                "review", "reviewer", new Rework("implement", 3),
                new Gate("implement", Map.of("code-owner", new RiskTier(tier))));
    }

    private static final WorkflowDefinition BASE = definition(RULES, SPECIFY, IMPLEMENT, TEST, REVIEW);

    private static WorkflowDefinition definition(IterationRules rules, Stage... stages) {
        return new WorkflowDefinition(
                new WorkflowRef("simple", "1.0.0"), List.of(stages), WorkflowResult.CHANGE, null, rules);
    }

    private static List<String> less(Stage... stages) {
        return ControlDifference.of(BASE, definition(RULES, stages), KEEPING).lessControl();
    }

    private static void assertLess(String word, List<String> found) {
        assertTrue(found.stream().anyMatch(line -> line.contains(word)), word + " in " + found);
    }

    @Test
    void namesTheGateForTheSpecification() {
        // Without rules about iterations, which a version that needs them could not leave out.
        assertLess(
                "specification",
                ControlDifference.of(BASE, definition(null, IMPLEMENT, TEST, REVIEW), KEEPING).lessControl());
    }

    @Test
    void namesAnApproverRoleThatIsGoneOrAskedLater() {
        assertLess("'code-owner' is gone", less(SPECIFY, IMPLEMENT, TEST, new Stage("review", "reviewer")));
        assertLess("asked from tier 3", less(SPECIFY, IMPLEMENT, TEST, review(3)));
    }

    @Test
    void namesWeakerChecksAndThresholds() {
        assertLess("'tests' is gone", less(SPECIFY, IMPLEMENT, test(List.of("secrets"), "high", 80), REVIEW));
        assertLess("minimum coverage is 70%", less(SPECIFY, IMPLEMENT, test(List.of("secrets", "tests"), "high", 70), REVIEW));
        assertLess("minimum coverage is gone",
                less(SPECIFY, IMPLEMENT, test(List.of("secrets", "tests"), "high", null), REVIEW));
        var lax = definition(RULES, SPECIFY, IMPLEMENT, test(List.of("secrets", "tests"), "medium", 80), REVIEW);
        assertLess("fail-on' is higher",
                ControlDifference.of(lax, BASE, KEEPING).lessControl());
    }

    @Test
    void namesAJudgingStageThatIsGoneOrNoLongerCoversTheChange() {
        assertLess("only judges, is gone", less(SPECIFY, IMPLEMENT, TEST,
                new Stage("sign", "security", null, REVIEW.gate())));
        var found = less(SPECIFY, IMPLEMENT, TEST, REVIEW, new Stage("fix", "coder"));
        assertLess("only judges, comes before", found);
        assertLess("check 'secrets' comes before", found);
        assertLess("approval as 'code-owner' comes before", found);
    }

    @Test
    void namesWeakerRulesForIterations() {
        var found = ControlDifference.of(
                        BASE, definition(new IterationRules(false, List.of(), List.of()), SPECIFY, IMPLEMENT, TEST, REVIEW),
                        KEEPING)
                .lessControl();

        assertLess("no longer required", found);
        assertLess("no longer approves a scope", found);
    }

    @Test
    void findsNothingInAStricterVersion() {
        var stages = new ArrayList<Stage>(List.of(SPECIFY, IMPLEMENT, test(List.of("secrets", "tests", "code"), "low", 90)));
        stages.add(review(1));
        stages.add(new Stage("security", "security", null, new Gate("implement", Map.of("security", RiskTier.LOWEST))));

        assertEquals(List.of(), less(stages.toArray(Stage[]::new)));
    }

    @Test
    void namesWhatIsWeakerInAVersionThatIsAlsoStricter() {
        var found = less(
                SPECIFY, IMPLEMENT, test(List.of("secrets", "code"), "low", 90), review(1),
                new Stage("security", "security", null, new Gate("implement", Map.of("security", RiskTier.LOWEST))));

        assertEquals(List.of("The check 'tests' is gone"), found);
    }

    @Test
    void findsNothingInRenamedStagesAndOtherRounds() {
        var renamed = new Stage(
                "code", "coder");
        var tested = new Stage("check", "tester", new Rework("code", 9), null, TEST.exit());
        var reviewed = new Stage("look", "reviewer", new Rework("code", 1),
                new Gate("code", REVIEW.gate().approvers()));

        assertEquals(List.of(), less(SPECIFY, renamed, tested, reviewed));
    }

    @Test
    void countsADroppedSignatureAsLessControlAndAnAddedOneNot() {
        var signed = new Stage(
                "review", "reviewer", new Rework("implement", 3),
                new Gate("implement", REVIEW.gate().approvers(), true));
        var signing = definition(
                new IterationRules(true, List.of("product-owner"), List.of("product-owner"), true),
                SPECIFY, IMPLEMENT, TEST, signed);

        var dropped = ControlDifference.of(signing, BASE, KEEPING).lessControl();
        var added = ControlDifference.of(BASE, signing, KEEPING);

        assertLess("Stage 'review': the gate no longer needs a signature", dropped);
        assertLess("a scope no longer needs a signature", dropped);
        assertEquals(List.of(), added.lessControl());
        assertTrue(added.changes().contains(new SettingChange("stage review.gate.signature", null, "true")));
        assertTrue(added.changes().contains(new SettingChange("iterations.signature", null, "true")));
    }

    @Test
    void countsWeakerRulesForReleasesAsLessControl() {
        var released = released(new ReleaseRules(List.of("qa-lead", "release-manager"), true, true));

        var weaker = ControlDifference.of(released, released(new ReleaseRules(List.of("qa-lead"), false, false)), KEEPING)
                .lessControl();
        var gone = ControlDifference.of(released, BASE, KEEPING).lessControl();
        var added = ControlDifference.of(BASE, released, KEEPING);

        assertLess("'release-manager' no longer approves a release", weaker);
        assertLess("a release no longer needs a signature", weaker);
        assertLess("no longer has an audit pack", weaker);
        assertEquals(List.of("Releases are no longer signed off"), gone);
        assertEquals(List.of(), added.lessControl());
        assertTrue(added.changes().contains(new SettingChange("release.approvers", null, "qa-lead, release-manager")));
        assertTrue(added.changes().contains(new SettingChange("release.audit-pack", null, "true")));
    }

    private static WorkflowDefinition released(ReleaseRules release) {
        return new WorkflowDefinition(
                BASE.ref(), BASE.stages(), WorkflowResult.CHANGE, null, RULES, release);
    }

    @Test
    void liststEachChangedSettingWithItsValues() {
        Consumer<List<SettingChange>> expect = changes -> {
            assertTrue(changes.contains(new SettingChange(
                    "stage review.gate.approvers.code-owner", "from tier 2", "from tier 1")), changes.toString());
            assertTrue(changes.contains(new SettingChange(
                    "stage test.exit.min-coverage", "80", null)), changes.toString());
        };

        expect.accept(ControlDifference.of(
                        BASE, definition(RULES, SPECIFY, IMPLEMENT, test(List.of("secrets", "tests"), "high", null), review(1)),
                        KEEPING)
                .changes());
    }
}
