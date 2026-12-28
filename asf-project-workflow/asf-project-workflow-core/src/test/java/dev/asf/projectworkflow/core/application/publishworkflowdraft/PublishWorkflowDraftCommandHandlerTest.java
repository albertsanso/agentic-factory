package dev.asf.projectworkflow.core.application.publishworkflowdraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.DraftChecks;
import dev.asf.projectworkflow.core.ProjectFixtures;
import dev.asf.projectworkflow.core.ProjectFixtures.Factory;
import dev.asf.projectworkflow.core.ProjectFixtures.InMemoryWorkflowDrafts;
import dev.asf.projectworkflow.core.PublishedWorkflow;
import dev.asf.projectworkflow.core.WorkflowDefinitionCheck;
import dev.asf.projectworkflow.core.WorkflowRefusal;
import dev.asf.projectworkflow.core.application.retireworkflowversion.RetireWorkflowVersionCommand;
import dev.asf.projectworkflow.core.application.retireworkflowversion.RetireWorkflowVersionCommandHandler;
import dev.asf.projectworkflow.core.application.settleworkflow.SettleWorkflowCommand;
import dev.asf.projectworkflow.core.application.settleworkflow.SettleWorkflowCommandHandler;
import dev.asf.projectworkflow.core.domain.model.DraftContent;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectBudget;
import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.Walk;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublications;
import dev.asf.workmanagement.api.IterationApi;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

/** Publishing, retiring and what waits for the end of an iteration. */
class PublishWorkflowDraftCommandHandlerTest {

    private final Factory factory = new Factory();
    private final InMemoryWorkflowDrafts drafts = new InMemoryWorkflowDrafts();
    private boolean iterating;
    private int walks;
    private int taken;

    private final IterationApi iterations = project -> iterating
            ? Optional.of(new IterationApi.RunningIteration(1, Instant.EPOCH, false))
            : Optional.empty();

    private final WorkflowPublications publications = new WorkflowPublications() {
        @Override
        public Outcome publish(
                WorkflowDefinition definition, WorkflowPublication publication, int revision, List<Project> moved) {
            if (taken > 0) {
                taken--;
                return Outcome.VERSION_TAKEN;
            }
            factory.published.add(definition);
            factory.publications.publications.put(publication.ref(), publication);
            moved.forEach(factory.projects::update);
            drafts.delete(definition.ref().name());
            return Outcome.STORED;
        }

        @Override
        public Outcome retire(WorkflowPublication retired, List<Project> released) {
            factory.publications.publications.put(retired.ref(), retired);
            released.forEach(factory.projects::update);
            return Outcome.STORED;
        }
    };

    private DraftChecks checks() {
        return new DraftChecks(
                factory.definitions(), factory.publications, new WorkflowDefinitionCheck(factory.roles()),
                factory.roles(),
                (definition, demands) -> {
                    walks++;
                    return new Walk(List.of(), List.of(), 1);
                },
                () -> factory.policy, factory.projects, factory.checks(), iterations,
                new dev.asf.projectworkflow.core.RecentSample(
                        (workflow, since, limit) -> java.util.List.of(), null, null, null, java.time.Clock.systemUTC()));
    }

    private DomainCommandResponse publish(int revision, String reason, String actor) {
        return new PublishWorkflowDraftCommandHandler(
                        drafts, factory.definitions(), checks(), factory.projects, factory.people, iterations,
                        publications, Clock.systemUTC())
                .handle(new PublishWorkflowDraftCommand("simple", revision, reason, actor));
    }

    /** As simple 2.0.0 with security asked at the last stage too: a stricter version, for the project payments. */
    private void stricterDraft() {
        var stages = new ArrayList<>(factory.simple.stages());
        var test = stages.get(2);
        stages.set(2, new Stage(
                test.id(), test.agentRole(), test.rework(),
                new Gate("implement", Map.of("code-owner", new RiskTier(2), "security", new RiskTier(1))),
                test.exit()));
        save(stages);
    }

    private void save(List<Stage> stages) {
        save(stages, List.of("payments"));
    }

    private void save(List<Stage> stages, List<String> projects) {
        drafts.drafts.put("simple", new WorkflowDraft(
                "simple", factory.simple.ref(), "Ours", "Use it.", new DraftContent(stages, null, null),
                new TreeSet<>(projects), 1, "ann", Instant.EPOCH));
    }

    private void project() {
        // Bob approves for the code and dave for security, as the class high asks.
        factory.projects.add(Project.createNew(
                ProjectFixtures.PAYMENTS,
                new ProjectSettings(
                        "Payments", "high", factory.simple.ref(), Set.of("api"), Set.of("bob", "dave"),
                        Map.of("code-owner", Set.of("bob"), "security", Set.of("dave")), Map.of(),
                        ProjectBudget.DEFAULTS),
                "olga"));
    }

    private Project stored() {
        return factory.projects.find(ProjectFixtures.PAYMENTS).orElseThrow();
    }

    private static void refused(DomainCommandResponse response, WorkflowRefusal.Reason reason, String message) {
        var refusal = (WorkflowRefusal) response.getResponse();
        assertEquals(reason, refusal.reason(), refusal.message());
        assertTrue(refusal.message().contains(message), refusal.message());
    }

    @Test
    void publishesAndMovesTheChosenProjects() {
        project();
        stricterDraft();

        var response = publish(1, "Because", "dave");

        var published = (PublishedWorkflow) response.getResponse();
        assertEquals(new WorkflowRef("simple", "2.0.1000"), published.ref());
        assertEquals(List.of(new PublishedWorkflow.Moved("payments", false)), published.projects());
        assertEquals(published.ref(), stored().settings().workflow());
        assertTrue(drafts.drafts.isEmpty());
    }

    @Test
    void refusesEachThingWithItsReason() {
        project();
        refused(publish(1, "r", "dave"), WorkflowRefusal.Reason.UNKNOWN, "no draft");
        stricterDraft();
        refused(publish(2, "r", "dave"), WorkflowRefusal.Reason.OUTDATED, "ann changed the draft");
        refused(publish(1, " ", "dave"), WorkflowRefusal.Reason.INVALID, "reason");
        save(List.of(new Stage("implement", "coder")), List.of());
        refused(publish(1, "r", "carol"), WorkflowRefusal.Reason.NEEDS_SECURITY, "approver role 'security'");
        factory.people.people.removeIf(person -> person.name().equals("bob"));
        stricterDraft();
        refused(publish(1, "r", "olga"), WorkflowRefusal.Reason.INVALID, "Project 'payments'");
        assertEquals(factory.simple.ref(), stored().settings().workflow());
    }

    @Test
    void refusesWhatAPolicyThatWasActivatedAfterTheCheckDemands() {
        project();
        stricterDraft();
        assertTrue(checks().check(drafts.drafts.get("simple")).publishable());
        var approvals = new java.util.HashMap<>(factory.policy.approvals());
        approvals.put("architect", RiskTier.LOWEST);
        factory.policy = new dev.asf.governance.api.PolicyDemands(
                "1.2.0", approvals, factory.policy.classes(), factory.policy.versionsWithClasses());

        refused(publish(1, "r", "dave"), WorkflowRefusal.Reason.INVALID, "'architect'");

        assertEquals(factory.simple.ref(), stored().settings().workflow());
        assertEquals(1, drafts.drafts.size());
    }

    @Test
    void anotherPublicationOrAChangeByAnOperatorReplacesTheVersionThatWaits() {
        project();
        stricterDraft();
        iterating = true;
        var first = ((PublishedWorkflow) publish(1, "r", "dave").getResponse()).ref();
        var stages = new ArrayList<>(factory.simple.stages());
        stages.add(new Stage(
                "look", "reviewer", null, new Gate("implement", Map.of("security", RiskTier.LOWEST))));
        save(stages);

        var second = ((PublishedWorkflow) publish(1, "r", "dave").getResponse()).ref();

        assertEquals(second, stored().next().ref());
        var changed = stored();
        changed.change(changed.settings().withWorkflow(first), "olga");
        factory.projects.update(changed);
        assertNull(stored().next());
    }

    @Test
    void checksAgainAndTakesTheNextNumberWhenOneIsTaken() {
        project();
        stricterDraft();
        taken = 1;

        assertTrue(publish(1, "r", "dave").isSuccess());

        assertEquals(2 * 2, walks);
    }

    @Test
    void waitsForAnIterationAndIsTakenOnOnceItIsClosed() {
        project();
        stricterDraft();
        iterating = true;
        var published = (PublishedWorkflow) publish(1, "r", "dave").getResponse();
        assertEquals(List.of(new PublishedWorkflow.Moved("payments", true)), published.projects());
        var settle = new SettleWorkflowCommandHandler(
                factory.projects, factory.versions(), factory.checks(), iterations);

        settle.handle(new SettleWorkflowCommand("payments"));
        assertEquals(factory.simple.ref(), stored().settings().workflow());
        assertEquals(published.ref(), stored().next().ref());

        iterating = false;
        settle.handle(new SettleWorkflowCommand("payments"));
        var revision = stored().revision();
        settle.handle(new SettleWorkflowCommand("payments"));
        assertEquals(published.ref(), stored().settings().workflow());
        assertNull(stored().next());
        assertEquals(revision, stored().revision());
    }

    @Test
    void aProjectThatNoLongerFitsKeepsItsVersionAndTheOneThatWaits() {
        project();
        stricterDraft();
        iterating = true;
        publish(1, "r", "dave");
        iterating = false;
        factory.people.people.removeIf(person -> person.name().equals("bob"));

        new SettleWorkflowCommandHandler(factory.projects, factory.versions(), factory.checks(), iterations)
                .handle(new SettleWorkflowCommand("payments"));

        assertEquals(factory.simple.ref(), stored().settings().workflow());
        var waiting = factory.reader().read(stored()).waiting();
        assertTrue(waiting.reasons().stream().anyMatch(reason -> reason.contains("'code-owner'")),
                waiting.reasons().toString());
    }

    @Test
    void retiringLeavesProjectsOnTheirVersionAndDropsWhatWaits() {
        project();
        stricterDraft();
        iterating = true;
        var ref = ((PublishedWorkflow) publish(1, "r", "dave").getResponse()).ref();
        var retire = new RetireWorkflowVersionCommandHandler(
                factory.publications, factory.definitions(), factory.projects, publications, Clock.systemUTC());

        refused(retire.handle(new RetireWorkflowVersionCommand(factory.simple.ref(), "r", "dave")),
                WorkflowRefusal.Reason.FILE, "definition file");
        refused(retire.handle(new RetireWorkflowVersionCommand(new WorkflowRef("x", "1.0.0"), "r", "dave")),
                WorkflowRefusal.Reason.UNKNOWN, "no workflow version");
        assertTrue(retire.handle(new RetireWorkflowVersionCommand(ref, "Mistake", "dave")).isSuccess());

        assertNull(stored().next());
        assertEquals(Optional.empty(), factory.versions().find(ref));
        // The same content can be published again, as nothing that can be chosen says it.
        iterating = false;
        stricterDraft();
        var again = (PublishedWorkflow) publish(1, "r", "dave").getResponse();
        assertEquals("2.0.1001", again.ref().version());
        // Projects that follow a retired version keep it.
        retire.handle(new RetireWorkflowVersionCommand(again.ref(), "r", "dave"));
        assertEquals(again.ref(), stored().settings().workflow());
    }
}
