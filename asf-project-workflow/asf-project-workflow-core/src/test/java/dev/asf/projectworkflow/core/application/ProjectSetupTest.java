package dev.asf.projectworkflow.core.application;

import dev.asf.projectworkflow.core.ProposedAutomaticMerge;
import dev.asf.projectworkflow.core.ProposedIterations;
import dev.asf.projectworkflow.core.domain.model.AutomaticMerge;
import dev.asf.projectworkflow.core.ProjectFixtures;
import org.albertsanso.commons.command.DomainCommandResponse;
import java.util.Optional;
import java.time.Instant;
import java.math.BigDecimal;
import dev.asf.workmanagement.api.IterationApi;
import static dev.asf.projectworkflow.core.ProjectFixtures.PAYMENTS;
import static dev.asf.projectworkflow.core.ProjectFixtures.proposal;
import static dev.asf.projectworkflow.core.ProjectFixtures.timeboxed;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.projectworkflow.core.DraftRejection;
import dev.asf.projectworkflow.core.ProjectAccessPolicy;
import dev.asf.projectworkflow.core.ProjectFixtures.Factory;
import dev.asf.projectworkflow.core.ProjectFixtures.InMemoryDrafts;
import dev.asf.projectworkflow.core.ProjectFixtures.Proposal;
import dev.asf.projectworkflow.core.ProjectRefusal;
import dev.asf.projectworkflow.core.ProjectRefusal.Reason;
import dev.asf.projectworkflow.core.ProjectsOverview;
import dev.asf.projectworkflow.core.TemplateReader;
import dev.asf.projectworkflow.core.WorkflowTemplates;
import dev.asf.projectworkflow.core.application.changeproject.ChangeProjectCommand;
import dev.asf.projectworkflow.core.application.changeproject.ChangeProjectCommandHandler;
import dev.asf.projectworkflow.core.application.checkproject.CheckProjectQuery;
import dev.asf.projectworkflow.core.application.checkproject.CheckProjectQueryHandler;
import dev.asf.projectworkflow.core.application.findproject.FindProjectQuery;
import dev.asf.projectworkflow.core.application.findproject.FindProjectQueryHandler;
import dev.asf.projectworkflow.core.application.findprojects.FindProjectsQuery;
import dev.asf.projectworkflow.core.application.findprojects.FindProjectsQueryHandler;
import dev.asf.projectworkflow.core.application.findworkflowtemplates.FindWorkflowTemplatesQuery;
import dev.asf.projectworkflow.core.application.findworkflowtemplates.FindWorkflowTemplatesQueryHandler;
import dev.asf.projectworkflow.core.application.saveprojectdraft.SaveProjectDraftCommand;
import dev.asf.projectworkflow.core.application.saveprojectdraft.SaveProjectDraftCommandHandler;
import dev.asf.projectworkflow.core.application.setupproject.SetUpProjectCommand;
import dev.asf.projectworkflow.core.application.setupproject.SetUpProjectCommandHandler;
import dev.asf.projectworkflow.core.domain.event.ProjectChangedEvent;
import dev.asf.projectworkflow.core.domain.event.ProjectSetUpEvent;
import dev.asf.projectworkflow.core.domain.model.ProjectDraft;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Setting up, changing and reading projects. */
class ProjectSetupTest {

    private final Factory factory = new Factory();
    private final InMemoryDrafts drafts = new InMemoryDrafts();

    @Test
    void setsUpAProjectAndRecordsWhoDidIt() {
        assertNull(setUp("payments", _ -> {}));

        var event = assertInstanceOf(ProjectSetUpEvent.class, factory.projects.events.getFirst());
        assertEquals("payments", event.project());
        assertEquals("olga", event.actor());
        assertTrue(event.changes().stream()
                .anyMatch(change -> change.setting().equals("riskClass")
                        && change.from() == null
                        && change.to().equals("high")));
    }

    @Test
    void aRefusedSetupStoresAndRecordsNothing() {
        assertEquals(Reason.INVALID, setUp("payments", p -> p.name = "").reason());
        assertEquals(Reason.INVALID, setUp("default", _ -> {}).reason());
        assertEquals(Reason.INVALID, setUp(null, _ -> {}).reason());
        assertTrue(factory.projects.all().isEmpty());
        assertTrue(factory.projects.events.isEmpty());

        setUp("payments", _ -> {});
        assertEquals(Reason.TAKEN, setUp("payments", p -> p.repositories = Set.of("web")).reason());
        assertEquals(Reason.TAKEN, setUp("other", _ -> {}).reason());
        // What the person can correct comes first.
        assertEquals(Reason.INVALID, setUp("other", p -> p.name = "").reason());

        factory.repositories = null;
        assertEquals(Reason.UNAVAILABLE, setUp("third", _ -> {}).reason());
        assertEquals(1, factory.projects.all().size());
    }

    @Test
    void aChangeRecordsOldAndNewValuesOfWhatChangedOnly() {
        setUp("payments", _ -> {});
        factory.projects.events.clear();

        assertNull(change(1, "olga", p -> {
            p.name = "Payments and refunds";
            p.members = Set.of("ann", "bob", "carol", "dave");
            p.approvers = Map.of("code-owner", Set.of("carol"), "security", Set.of("dave"));
        }));

        var event = assertInstanceOf(ProjectChangedEvent.class, factory.projects.events.getFirst());
        assertEquals(List.of("name", "members", "approvers"),
                event.changes().stream().map(change -> change.setting()).toList());
        assertEquals("code-owner: bob; security: dave", event.changes().getLast().from());
        assertEquals("code-owner: carol; security: dave", event.changes().getLast().to());

        // The same again changes nothing, and the revision stays.
        factory.projects.events.clear();
        assertNull(change(2, "olga", p -> {
            p.name = "Payments and refunds";
            p.members = Set.of("ann", "bob", "carol", "dave");
            p.approvers = Map.of("code-owner", Set.of("carol"), "security", Set.of("dave"));
        }));
        assertTrue(factory.projects.events.isEmpty());
        assertEquals(2, factory.projects.find(PAYMENTS).orElseThrow().revision());
    }

    @Test
    void refusesAChangeOfWhatSomebodyElseChangedOrThatDoesNotExist() {
        setUp("payments", _ -> {});
        assertNull(change(1, "olga", p -> p.name = "First"));

        assertEquals(Reason.OUTDATED, change(1, "olga", p -> p.name = "Second").reason());
        assertEquals("First", factory.projects.find(PAYMENTS).orElseThrow().settings().name());
        for (var key : List.of("nothing", "default", "No Key")) {
            assertEquals(Reason.UNKNOWN, refusal(new ChangeProjectCommandHandler(
                            factory.projects, factory.checks(), factory.people, _ -> Optional.ofNullable(running))
                    .handle(new ChangeProjectCommand(key, 1, proposal().build(), "olga"))).reason());
        }
    }

    @Test
    void onlyAnOperatorWhoIsASecurityApproverWeakensAProject() {
        factory.people.people.add(new dev.asf.projectworkflow.core.domain.model.Person("otto", true, true, Set.of(), true));
        setUp("payments", p -> p.repositories = Set.of("api", "app"));

        for (Consumer<Proposal> weaker : List.<Consumer<Proposal>>of(
                p -> {
                    p.riskClass = "low";
                    p.repositories = Set.of("api", "app");
                },
                p -> p.repositories = Set.of("api"),
                p -> p.repositories = Set.of("api", "web"))) {
            assertEquals(Reason.NEEDS_SECURITY, change(1, "otto", weaker).reason());
        }
        var kept = factory.projects.find(PAYMENTS).orElseThrow().settings();
        assertEquals("high", kept.riskClass());
        assertEquals(Set.of("api", "app"), kept.repositories());

        // Adding one is up to every operator, and olga has the role.
        assertNull(change(1, "otto", p -> p.repositories = Set.of("api", "app", "web")));
        assertNull(change(2, "olga", p -> {
            p.riskClass = "low";
            p.repositories = Set.of("api");
        }));
    }

    @Test
    void checkingSavesNothingAndSaysWhetherItCanBeAsked() {
        var handler = new CheckProjectQueryHandler(factory.projects, factory.checks());
        assertTrue(handler.handle(new CheckProjectQuery("payments", false, proposal().build()))
                .getResponse().problems().isEmpty());
        assertTrue(factory.projects.all().isEmpty());

        setUp("payments", _ -> {});
        assertTrue(handler.handle(new CheckProjectQuery("payments", true, proposal().build()))
                .getResponse().problems().isEmpty());
        assertEquals(2, handler.handle(new CheckProjectQuery("payments", false, proposal().build()))
                .getResponse().problems().size());

        factory.repositories = null;
        assertFalse(handler.handle(new CheckProjectQuery("payments", true, proposal().build())).isSuccess());
    }

    @Test
    void membersReadTheirProjectAndOnlyOperatorsWhatIsLeftToSetUp() {
        setUp("payments", _ -> {});
        drafts.save(new ProjectDraft(new dev.asf.projectworkflow.core.domain.model.ProjectKey("next"), "{}", "olga",
                Clock.systemUTC().instant()));

        assertEquals(1, overview("ann").projects().size());
        assertNull(overview("ann").setup());
        assertEquals(0, overview("carol").projects().size());
        assertNull(overview("adam").setup());
        assertEquals(1, overview("adam").projects().size());
        assertEquals(List.of("app", "web"), overview("olga").setup().withoutProject());
        assertEquals("next", overview("olga").setup().drafts().getFirst().value());
        factory.repositories = null;
        assertNull(overview("olga").setup().withoutProject());

        var access = new ProjectAccessPolicy(factory.projects, factory.people);
        var find = new FindProjectQueryHandler(factory.projects, access, factory.reader());
        var read = find.handle(new FindProjectQuery("payments", "ann")).getResponse();
        assertEquals("{code-owner=tier 1, security=tier 2}", read.required().toString());
        assertFalse(find.handle(new FindProjectQuery("payments", "carol")).isSuccess());
        assertFalse(find.handle(new FindProjectQuery("nothing", "ann")).isSuccess());
        assertFalse(find.handle(new FindProjectQuery("Not A Key", "ann")).isSuccess());
    }

    @Test
    void comparesTheVersionsForAClass() {
        var plain = templates("high").templates().getFirst();
        assertEquals("plain@1.0.0", plain.definition().ref().toString());
        assertEquals(2, plain.unfit().size());
        assertEquals("{code-owner=tier 1, security=tier 2}", plain.approvals().toString());
        assertEquals("Title of plain@1.0.0", plain.description().title());

        assertTrue(templates("high").templates().getLast().unfit().isEmpty());
        assertTrue(templates(null).templates().getFirst().unfit().isEmpty());
        assertEquals("{code-owner=tier 2, security=tier 3}",
                templates(null).templates().getFirst().approvals().toString());
        assertNull(templates("extreme"));
    }

    @Test
    void keepsADraftUncheckedUpToItsLimit() {
        assertNull(save("next", "{\"name\":\"\"}"));
        assertNull(save("next", "x".repeat(ProjectDraft.MAX_BYTES)));
        // In bytes and not in characters.
        assertEquals(DraftRejection.TOO_LARGE, save("next", "é".repeat(ProjectDraft.MAX_BYTES / 2 + 1)));
        assertEquals(DraftRejection.INVALID_KEY, save("Not A Key", "{}"));
        assertEquals(DraftRejection.INVALID_KEY, save("default", "{}"));
        assertEquals(1, drafts.keys().size());
        assertEquals(ProjectDraft.MAX_BYTES, drafts.drafts.get("next").content().length());
    }

    private DraftRejection save(String key, String content) {
        var response = new SaveProjectDraftCommandHandler(drafts, Clock.systemUTC())
                .handle(new SaveProjectDraftCommand(key, content, "olga"));
        return response.isSuccess() ? null : (DraftRejection) response.getResponse();
    }

    private WorkflowTemplates templates(String riskClass) {
        var response = new FindWorkflowTemplatesQueryHandler(
                        new TemplateReader(factory.versions(), () -> factory.policy))
                .handle(new FindWorkflowTemplatesQuery(riskClass));
        return response.isSuccess() ? response.getResponse() : null;
    }

    private ProjectsOverview overview(String user) {
        return new FindProjectsQueryHandler(
                        factory.projects, drafts, new ProjectAccessPolicy(factory.projects, factory.people),
                        factory.reader(), factory.people, factory.sandboxes())
                .handle(new FindProjectsQuery(user))
                .getResponse();
    }

    @Test
    void onlyASecurityApproverAllowsAutomaticMergingAndEveryOperatorRestrictsIt() {
        factory.people.people.add(new dev.asf.projectworkflow.core.domain.model.Person("otto", true, true, Set.of(), true));
        factory.reviewed();
        Consumer<Proposal> reviewed = p -> p.workflow = "reviewed@1.0.0";

        assertEquals(Reason.NEEDS_SECURITY, refusal(new SetUpProjectCommandHandler(
                        factory.projects, factory.checks(), factory.people)
                .handle(new SetUpProjectCommand(
                        "payments", proposal().with(reviewed.andThen(merging(0, null))).build(), "otto")))
                .reason());
        assertNull(setUp("payments", reviewed));
        assertNull(merged());

        assertEquals(Reason.NEEDS_SECURITY, change(1, "otto", reviewed.andThen(merging(0, null))).reason());
        assertNull(merged());
        factory.projects.events.clear();
        assertNull(change(1, "olga", reviewed.andThen(merging(0, 50))));
        assertEquals(new AutomaticMerge(0, 50), merged());
        var event = assertInstanceOf(ProjectChangedEvent.class, factory.projects.events.getFirst());
        assertEquals("up to tier 0, 50 % reviewed", event.changes().getFirst().to());

        // A client that says nothing keeps it.
        assertNull(change(2, "otto", reviewed));
        assertEquals(new AutomaticMerge(0, 50), merged());

        assertEquals(Reason.NEEDS_SECURITY, change(2, "otto", reviewed.andThen(merging(1, 50))).reason());
        assertEquals(Reason.NEEDS_SECURITY, change(2, "otto", reviewed.andThen(merging(0, 20))).reason());
        assertNull(change(2, "olga", reviewed.andThen(merging(1, 20))));
        assertEquals(new AutomaticMerge(1, 20), merged());

        // Less of it is up to every operator: a higher share, a lower tier, none at all.
        assertNull(change(3, "otto", reviewed.andThen(merging(1, null))));
        assertNull(change(4, "otto", reviewed.andThen(merging(0, null))));
        assertNull(change(5, "otto", reviewed.andThen(
                p -> p.automaticMerge = new ProposedAutomaticMerge(false, null, null))));
        assertNull(merged());
    }

    private AutomaticMerge merged() {
        return factory.projects.find(PAYMENTS).orElseThrow().settings().automaticMerge();
    }

    private static Consumer<Proposal> merging(int tier, Integer share) {
        return p -> p.automaticMerge = new ProposedAutomaticMerge(null, tier, share);
    }

    /** Null if it was set up. */
    private ProjectRefusal setUp(String key, Consumer<Proposal> change) {
        return refusal(new SetUpProjectCommandHandler(factory.projects, factory.checks(), factory.people)
                .handle(new SetUpProjectCommand(key, proposal().with(change).build(), "olga")));
    }

    /** Null if it was changed. */
    private ProjectRefusal change(int revision, String actor, Consumer<Proposal> change) {
        return refusal(new ChangeProjectCommandHandler(factory.projects, factory.checks(), factory.people, _ -> Optional.ofNullable(running))
                .handle(new ChangeProjectCommand("payments", revision, proposal().with(change).build(), actor)));
    }

    private static ProjectRefusal refusal(org.albertsanso.commons.command.DomainCommandResponse response) {
        return response.isSuccess() ? null : (ProjectRefusal) response.getResponse();
    }

    /** The iteration of the project that is active or in review; a planned or closed one is none. */
    private IterationApi.RunningIteration running;

    @Test
    void theWorkflowAndTheWayToIterateChangeOnlyBetweenIterations() {
        factory.files = List.of(
                ProjectFixtures.Factory.file(factory.simple), ProjectFixtures.Factory.file(factory.covered));
        factory.measured = Set.of("api");
        factory.projects.add(dev.asf.projectworkflow.core.domain.model.Project.createNew(PAYMENTS,
                factory.checks().checkNew("payments", proposal().with(p -> p.iterations = timeboxed()).build())
                        .settings().orElseThrow(),
                "olga"));
        var end = Instant.parse("2027-01-07T10:00:00Z");
        for (var inReview : List.of(false, true)) {
            running = new IterationApi.RunningIteration(14, end, inReview);
            for (var switched : List.<Consumer<ProjectFixtures.Proposal>>of(
                    p -> p.workflow = "simple@3.0.0",
                    p -> p.iterations = new ProposedIterations("continuous", null, null, null, null, null))) {
                var refusal = refusal(changing(1, switched));
                assertEquals(Reason.ITERATING, refusal.reason());
                assertTrue(refusal.message().contains(inReview
                        ? "once iteration 14, which is in review, is closed"
                        : "once iteration 14, which ends on 7 January 2027, is closed"), refusal.message());
            }
        }
        // Everything else can change, also what the next iteration starts with.
        assertTrue(changing(1, p -> {
            p.members = Set.of("ann", "bob", "carol", "dave");
            p.workItemBudget = new BigDecimal(30);
            p.iterations = new ProposedIterations("timeboxed", 3, BigDecimal.TEN, BigDecimal.TEN, 60, null);
        }).isSuccess());

        // Planned or closed: nothing runs.
        running = null;
        assertTrue(changing(2, p -> p.workflow = "simple@3.0.0").isSuccess());
    }

    private DomainCommandResponse changing(int revision, Consumer<ProjectFixtures.Proposal> change) {
        return new ChangeProjectCommandHandler(
                        factory.projects, factory.checks(), factory.people, _ -> Optional.ofNullable(running))
                .handle(new ChangeProjectCommand("payments", revision, proposal().with(change).build(), "olga"));
    }
}
