package dev.asf.projectworkflow.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.projectworkflow.core.ProjectFixtures.Factory;
import dev.asf.projectworkflow.core.domain.model.Demands;
import dev.asf.projectworkflow.core.domain.model.DraftContent;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.Walk;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.port.WorkflowWalks;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class DraftChecksTest {

    private final Factory factory = new Factory();
    private final List<Demands> walked = new ArrayList<>();

    /** Misses the check {@code secrets} wherever it is demanded and the definition has a stage {@code fix}. */
    private final WorkflowWalks walks = (definition, demands) -> {
        walked.add(demands);
        var missing = !demands.checks().isEmpty()
                && definition.stages().stream().anyMatch(stage -> stage.id().equals("fix"));
        return new Walk(
                missing
                        ? List.of(new Walk.Violation(
                                Walk.Kind.CHECK, "secrets", "fix", List.of("implement", "test", "fix")))
                        : List.of(),
                List.of(),
                3);
    };

    private DraftChecks checks() {
        return new DraftChecks(
                factory.definitions(), factory.publications,
                new WorkflowDefinitionCheck(factory.roles()), factory.roles(), walks, () -> factory.policy,
                factory.projects, factory.checks(), project -> Optional.empty(),
                new dev.asf.projectworkflow.core.RecentSample(
                        (workflow, since, limit) -> java.util.List.of(), null, null, null, java.time.Clock.systemUTC()));
    }

    private WorkflowDraft draft(List<Stage> stages, String... projects) {
        return new WorkflowDraft(
                "simple", factory.simple.ref(), null, null, new DraftContent(stages, null, null),
                new TreeSet<>(List.of(projects)), 1, "ann", Instant.EPOCH);
    }

    private void setUp() {
        factory.projects.add(dev.asf.projectworkflow.core.domain.model.Project.createNew(
                ProjectFixtures.PAYMENTS, ProjectFixtures.settings("api"), "olga"));
    }

    private static List<Stage> with(WorkflowDefinition base, Stage added) {
        var stages = new ArrayList<>(base.stages());
        stages.add(added);
        return stages;
    }

    @Test
    void namesTheProjectTheClassAndTheCheckThatAreMissed() {
        setUp();

        var found = checks().check(draft(with(factory.simple, new Stage("fix", "coder")), "payments"));

        assertFalse(found.publishable());
        assertEquals("simple@2.0.1000", found.ref().toString());
        var message = found.violations().getFirst().message();
        assertTrue(message.contains("the risk class 'high' of the project 'payments'"), message);
        assertTrue(message.contains("'secrets'") && message.contains("stage 'fix'"), message);
    }

    @Test
    void canBePublishedForNoProjectAndNamesTheClassesThatCannotChooseIt() {
        var found = checks().check(draft(List.of(new Stage("implement", "coder"))));

        assertTrue(found.publishable(), found.refusals().toString());
        assertEquals(List.of("high"), found.unfit().stream().map(DraftCheck.ClassFit::name).toList());
        assertEquals(1, walked.size());
        assertEquals(Demands.class, walked.getFirst().getClass());
    }

    @Test
    void marksWhatIsDemandedWithItsSources() {
        setUp();

        var demands = checks().check(draft(factory.simple.stages(), "payments")).demands();

        var codeOwner = demands.stream().filter(d -> "code-owner".equals(d.item())).findFirst().orElseThrow();
        assertEquals(1, codeOwner.tier().level());
        assertEquals(2, codeOwner.sources().size());
        assertTrue(demands.stream().anyMatch(d -> d.kind() == Walk.Kind.SPECIFICATION));
    }

    @Test
    void namesAnUnchangedDraftAndAProblemWithItsStage() {
        var same = checks().check(draft(factory.simple.stages()));
        assertTrue(same.problem().message().contains("equals simple@2.0.0"), same.problem().message());

        var wrong = checks().check(draft(List.of(new Stage("implement", "nobody"))));
        assertEquals("implement", wrong.problem().stage());
        assertFalse(wrong.publishable());
    }

    @Test
    void namesAProjectThatDoesNotExistAndOneThatDoesNotFit() {
        setUp();

        var found = checks().check(draft(List.of(new Stage("implement", "coder")), "payments", "nowhere"));

        assertFalse(found.publishable());
        assertTrue(found.refusals().stream().anyMatch(r -> r.startsWith("Project 'nowhere'")));
        assertTrue(found.refusals().stream().anyMatch(r -> r.startsWith("Project 'payments'")));
    }
}
