package dev.asf.projectworkflow.core;

import static dev.asf.projectworkflow.core.ProjectFixtures.PAYMENTS;
import static dev.asf.projectworkflow.core.ProjectFixtures.proposal;
import static dev.asf.projectworkflow.core.ProjectFixtures.timeboxed;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.api.PolicyDemands;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.core.ProjectFixtures.Factory;
import dev.asf.projectworkflow.core.ProjectFixtures.Proposal;
import dev.asf.projectworkflow.core.domain.model.Person;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Every rule about the settings of a project, each problem with the step where it belongs. */
class ProjectChecksTest {

    private final Factory factory = new Factory();

    @Test
    void acceptsAProjectThatHasEverything() {
        var findings = check(_ -> {});

        assertEquals(List.of(), findings.problems());
        assertEquals(List.of(), findings.warnings());
        assertEquals("simple@2.0.0", findings.settings().orElseThrow().workflow().toString());
    }

    @Test
    void namesEachProblemAtItsStepAndAllOfThemAtOnce() {
        var findings = factory.checks().checkNew("Not A Key", new Proposal().with(p -> {
            p.name = " ";
            p.riskClass = null;
            p.workflow = null;
            p.repositories = Set.of("nowhere");
            p.members = Set.of("zoe");
            p.approvers = Map.of();
            p.workItemBudget = BigDecimal.ZERO;
        }).build());

        assertTrue(findings.settings().isEmpty());
        assertEquals(
                List.of(SetupStep.BASICS, SetupStep.BASICS, SetupStep.BASICS, SetupStep.BASICS, SetupStep.TEMPLATE,
                        SetupStep.PEOPLE, SetupStep.PEOPLE, SetupStep.PEOPLE, SetupStep.PEOPLE),
                findings.problems().stream().map(ProjectProblem::step).toList());
    }

    @Test
    void refusesAKeyThatIsReservedOrTaken() {
        assertEquals(
                "The key 'default' is that of the project of everything that has no other one",
                only(factory.checks().checkNew("default", proposal().build())).message());

        existing("web");
        var taken = only(factory.checks().checkNew("payments", proposal().build()));
        assertTrue(taken.taken());
        assertEquals("There is a project 'payments' already", taken.message());
    }

    @Test
    void refusesRepositoriesThatAreTakenOrNotConfiguredAndNamesThem() {
        existing("api");

        var findings = factory.checks()
                .checkNew("other", proposal().with(p -> p.repositories = Set.of("api", "gone")).build());

        assertEquals(
                List.of("The repository 'api' belongs to the project 'payments'",
                        "The repository 'gone' is not configured"),
                messages(findings));
        assertEquals(List.of(true, false), findings.problems().stream().map(ProjectProblem::taken).toList());
    }

    @Test
    void aProjectKeepsItsOwnRepositoriesAlsoOneThatIsNoLongerConfigured() {
        var project = existing("api");
        factory.repositories = List.of("app");

        assertEquals(List.of(), messages(factory.checks()
                .checkChange(project, proposal().with(p -> p.repositories = Set.of("api", "app")).build())));
    }

    @Test
    void withoutClassesInTheActivePolicyNoProjectCanBeSetUpAndItSaysWhatToActivate() {
        factory.policy = new PolicyDemands("1.0.0", factory.policy.approvals(), List.of(), List.of("1.2.0", "1.1.0"));

        var problem = check(_ -> {}).problems().getFirst();

        assertEquals(SetupStep.BASICS, problem.step());
        assertEquals("The active policy version 1.0.0 defines no risk class: a version with risk classes, such as "
                + "1.2.0, must be activated first", problem.message());
    }

    @Test
    void refusesAClassThatTheActivePolicyDoesNotDefine() {
        assertEquals(
                "The active policy version 1.1.0 does not define the risk class 'extreme'",
                only(check(p -> p.riskClass = "extreme")).message());
    }

    @Test
    void theClassDecidesWhichVersionsCanBeChosen() {
        assertEquals(
                List.of("The risk class 'high' requires an approved specification, and plain@1.0.0 has no gate for one",
                        "The risk class 'high' requires the check 'secrets', and no stage of plain@1.0.0 has it"),
                messages(check(p -> p.workflow = "plain@1.0.0")));
        assertEquals(List.of(), messages(check(p -> {
            p.riskClass = "low";
            p.workflow = "plain@1.0.0";
        })));
    }

    @Test
    void refusesAVersionWithoutAFileOrThatResultsInAReview() {
        assertEquals("No file defines the workflow version simple@9.0.0",
                messages(check(p -> p.workflow = "simple@9.0.0")).getFirst());
        assertEquals("A project needs a workflow version, such as simple@2.0.0",
                messages(check(p -> p.workflow = "simple")).getFirst());

        var files = new ArrayList<>(factory.files);
        files.add(new DeclaredWorkflow("review.yaml", "review", "1.0.0",
                List.of(new dev.asf.projectworkflow.core.domain.model.Stage("review", "reviewer")), "review"));
        factory.files = files;
        assertEquals("review@1.0.0 results in a review and not in a change",
                messages(check(p -> p.workflow = "review@1.0.0")).getFirst());
    }

    @Test
    void aProjectKeepsAVersionWhoseFileIsGoneAndIsToldSo() {
        var project = existing("api");
        factory.files = List.of(ProjectFixtures.Factory.file(factory.covered));

        var findings = factory.checks().checkChange(project, proposal().with(p -> p.name = "Renamed").build());

        assertEquals(List.of(), messages(findings));
        assertTrue(findings.warnings().getFirst().message().contains("The file of simple@2.0.0 is gone"));
        assertEquals("simple@3.0.0", factory.reader().read(project).newerWorkflow().toString());
        // Another project cannot choose it.
        assertEquals(1, check(p -> p.repositories = Set.of("web")).problems().size());
    }

    @Test
    void refusesACoverageThatCannotBeMeasuredForARepositoryOfTheProject() {
        factory.files = List.of(ProjectFixtures.Factory.file(factory.simple), ProjectFixtures.Factory.file(factory.covered));
        factory.measured = Set.of("api");
        Consumer<Proposal> covered = p -> p.workflow = "simple@3.0.0";

        assertEquals(List.of(), messages(check(covered)));
        assertEquals(
                "simple@3.0.0 asks for the coverage of tests, and the repository 'app' has no settings to measure it",
                only(check(covered.andThen(p -> p.repositories = Set.of("api", "app")))).message());
    }

    @Test
    void refusesEndToEndTestsThatARepositoryOfTheProjectCannotRun() {
        factory.files = List.of(ProjectFixtures.Factory.file(factory.simple), ProjectFixtures.Factory.file(factory.endToEnd));
        factory.tested = Set.of("api");
        Consumer<Proposal> tested = p -> p.workflow = "simple@4.0.0";

        assertEquals(List.of(), messages(check(tested)));
        assertEquals(
                "simple@4.0.0 asks for end-to-end tests, and the repository 'app' has no settings to run them",
                only(check(tested.andThen(p -> p.repositories = Set.of("api", "app")))).message());
    }

    @Test
    void aProjectCanAddApprovalsAndNotRemoveOne() {
        // The class asks for code owners from tier 1 and the policy alone from tier 2 on.
        assertEquals(
                "The project names 'code-owner' from tier 3 on, but it is required from tier 1 on: a project can only add "
                        + "approvals",
                only(check(p -> p.approvals = Map.of("code-owner", 3))).message());
        assertEquals(SetupStep.TEMPLATE, only(check(p -> p.approvals = Map.of("security", 3))).step());
        assertEquals(List.of(), messages(check(p -> p.approvals = Map.of("security", 1))));
        assertEquals(List.of(), messages(check(p -> p.approvals = Map.of("security", 2))));

        // A new role needs somebody, and a role that is none is refused.
        assertEquals("Nobody approves as 'legal', which is required from tier 2 on: name a member who has this role",
                only(check(p -> p.approvals = Map.of("legal", 2))).message());
        for (var wrong : List.of(Map.of("requester", 1), Map.of("Legal Team", 1), Map.of("legal", 0), Map.of("legal", 4))) {
            assertEquals(1, check(p -> p.approvals = wrong).problems().size(), wrong.toString());
        }
    }

    @Test
    void theGatesOfTheWorkflowCountTooForWhatAProjectCanAdd() {
        // No class asks for more here: the gate of the version and the policy both name code owners from tier 2 on.
        assertEquals(1, check(p -> {
            p.riskClass = "low";
            p.approvals = Map.of("code-owner", 3);
        }).problems().size());
    }

    @Test
    void everyRoleThatCanBeRequiredNeedsAMemberWhoHasIt() {
        assertEquals(
                "Nobody approves as 'security', which is required from tier 2 on: name a member who has this role",
                only(check(p -> p.approvers = Map.of("code-owner", Set.of("bob")))).message());
        // Without the class, the policy asks from tier 3 on.
        assertTrue(only(check(p -> {
                    p.riskClass = "low";
                    p.approvers = Map.of("code-owner", Set.of("bob"));
                })).message().contains("'security', which is required from tier 3 on"));
    }

    @Test
    void refusesAnApproverWithoutTheRoleOrWhoIsNoMemberOrNoUser() {
        var withoutRole = messages(check(p ->
                p.approvers = Map.of("code-owner", Set.of("bob", "ann"), "security", Set.of("dave"))));
        assertEquals(
                List.of("'ann' cannot approve as 'code-owner': the user configuration does not give them this role"),
                withoutRole);
        assertEquals(
                List.of("'carol' approves as 'code-owner' and must be a member"),
                messages(check(p ->
                        p.approvers = Map.of("code-owner", Set.of("bob", "carol"), "security", Set.of("dave")))));
        assertEquals(
                List.of("The member 'zoe' is no user"),
                messages(check(p -> p.members = Set.of("bob", "dave", "zoe"))));
    }

    @Test
    void warnsOfTooFewDifferentPeopleAndAcceptsThemAnyway() {
        Consumer<Proposal> onePerson = p -> p.approvers = Map.of("code-owner", Set.of("bob"), "security", Set.of("bob"));

        var findings = check(onePerson);

        assertEquals(List.of(), messages(findings));
        assertTrue(findings.settings().isPresent());
        assertEquals(
                "From tier 2 on, a change needs approvals as 'code-owner' and 'security' from different people, and too "
                        + "few are named for these roles: such a change cannot be approved",
                findings.warnings().getFirst().message());
        // For low, both are asked together only at tier 3.
        assertTrue(check(onePerson.andThen(p -> p.riskClass = "low"))
                .warnings().getFirst().message().startsWith("From tier 3 on"));
        // Whoever has both roles leaves one of them to the other person.
        assertEquals(List.of(), check(p -> {
            p.members = Set.of("bob", "carol");
            p.approvers = Map.of("code-owner", Set.of("bob", "carol"), "security", Set.of("bob"));
        }).warnings());
    }

    @Test
    void saysWhatAProjectLacksAfterThePolicyOrTheUsersChanged() {
        var project = existing("api");
        assertEquals(List.of(), factory.checks().lacks(project).problems());

        factory.people.people.removeIf(person -> person.name().equals("dave"));
        assertEquals(
                List.of("The member 'dave' is no user",
                        "Nobody approves as 'security', which is required from tier 2 on: name a member who has this "
                                + "role"),
                messages(factory.checks().lacks(project)));

        factory.people.people.add(new Person("dave", false, false, Set.of("security"), true));
        factory.policy = new PolicyDemands(
                "1.2.0", Map.of("code-owner", new RiskTier(2), "legal", new RiskTier(3)), factory.policy.classes(),
                List.of("1.2.0"));
        assertTrue(only(factory.checks().lacks(project)).message().contains("'legal', which is required from tier 3"));
        // What is shown does not depend on the process that knows the repositories.
        factory.repositories = null;
        assertEquals(1, factory.checks().lacks(project).problems().size());
    }

    // -------------------------------------------------------------------------------------------- iterations

    @Test
    void aTemplateThatRequiresIterationsLeavesNoContinuousFlow() {
        factory.files = List.of(ProjectFixtures.Factory.file(factory.simple), ProjectFixtures.Factory.file(factory.boxed));
        assertEquals(List.of(), messages(check(_ -> {})), "a project that says nothing has continuous flow");
        assertEquals(null, check(_ -> {}).settings().orElseThrow().iterations());
        for (var mode : java.util.Arrays.asList(
                null, new ProposedIterations("continuous", null, null, null, null, null))) {
            var problem = only(check(p -> {
                p.workflow = "boxed@1.0.0";
                p.iterations = mode;
            }));
            assertEquals(SetupStep.ITERATIONS, problem.step());
            assertEquals("boxed@1.0.0 requires iterations, so the project cannot work in continuous flow",
                    problem.message());
        }
    }

    @Test
    void theRolesThatApproveAScopeMustBeHeldByMembers() {
        factory.files = List.of(ProjectFixtures.Factory.file(factory.simple), ProjectFixtures.Factory.file(factory.boxed));
        var problem = only(check(p -> {
            p.workflow = "boxed@1.0.0";
            p.iterations = timeboxed();
        }));
        assertEquals(SetupStep.PEOPLE, problem.step());
        assertTrue(problem.message().contains("Nobody approves as 'product-owner', which boxed@1.0.0 requires"));

        factory.people.people.add(new Person("paula", false, false, Set.of("product-owner"), true));
        var complete = check(p -> {
            p.workflow = "boxed@1.0.0";
            p.iterations = timeboxed();
            p.members = Set.of("ann", "bob", "dave", "paula");
            p.approvers = Map.of("code-owner", Set.of("bob"), "security", Set.of("dave"),
                    "product-owner", Set.of("paula"));
        });
        assertEquals(List.of(), messages(complete));
        assertEquals(2, complete.settings().orElseThrow().iterations().weeks());
        // A change of the scope needs a product owner and security: the same person cannot be both.
        factory.people.people.add(new Person("sam", false, false, Set.of("product-owner", "security"), true));
        var alone = check(p -> {
            p.workflow = "boxed@1.0.0";
            p.iterations = timeboxed();
            p.members = Set.of("bob", "sam");
            p.approvers = Map.of("code-owner", Set.of("bob"), "security", Set.of("sam"), "product-owner", Set.of("sam"));
        });
        assertTrue(alone.warnings().toString().contains("'product-owner' and 'security' from different people"));
    }

    @Test
    void iterationsNeedASpecificationAndAmountsAboveZero() {
        assertTrue(only(check(p -> {
            p.riskClass = "low";
            p.workflow = "plain@1.0.0";
            p.iterations = timeboxed();
        })).message().contains("plain@1.0.0 has no stage that writes a specification"));

        var zero = check(p -> p.iterations = new ProposedIterations(
                "timeboxed", 0, java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, 0, java.math.BigDecimal.ZERO));
        assertEquals(5, zero.problems().size());
        assertTrue(zero.problems().stream().allMatch(problem -> problem.step() == SetupStep.ITERATIONS));
        assertEquals(4, check(p -> p.iterations = new ProposedIterations(
                "timeboxed", null, null, null, null, null)).problems().size(), "only the cost follows a default");
        assertEquals(1, check(p -> p.iterations = new ProposedIterations(
                "sometimes", null, null, null, null, null)).problems().size());
    }

    @Test
    void aChangeThatSaysNothingKeepsHowTheProjectIterates() {
        var settings = factory.checks()
                .checkNew("payments", proposal().with(p -> p.iterations = timeboxed()).build()).settings().orElseThrow();
        factory.projects.add(Project.createNew(PAYMENTS, settings, "olga"));
        var project = factory.projects.find(PAYMENTS).orElseThrow();

        assertEquals(settings.iterations(),
                factory.checks().checkChange(project, proposal().build()).settings().orElseThrow().iterations());
        var continuous = new ProposedIterations("continuous", null, null, null, null, null);
        assertEquals(null, factory.checks()
                .checkChange(project, proposal().with(p -> p.iterations = continuous).build())
                .settings().orElseThrow().iterations());
    }

    // -------------------------------------------------------------------------------------------- signatures

    @Test
    void aRoleThatMustSignNeedsAMemberWithAPassword() {
        signing();
        factory.people.people.removeIf(person -> person.name().equals("dave"));
        factory.people.people.add(new Person("dave", false, false, Set.of("security"), false));

        var problem = only(check(p -> p.workflow = "signed@1.0.0"));

        assertEquals(SetupStep.PEOPLE, problem.step());
        assertEquals("signed@1.0.0 asks for a signature as 'security', and 'dave' cannot sign: a member who has this "
                + "role needs a password", problem.message());
        // The same people are enough for a workflow that asks for none.
        assertEquals(List.of(), messages(check(_ -> {})));
        assertEquals(List.of(), check(_ -> {}).warnings());
    }

    @Test
    void namesTheRequestersWhoCannotSignTheirSpecification() {
        signing();
        factory.people.people.removeIf(person -> person.name().equals("ann"));
        factory.people.people.add(new Person("ann", false, false, Set.of(), false));

        var findings = check(p -> p.workflow = "signed@1.0.0");

        assertEquals(List.of(), messages(findings));
        assertEquals(
                List.of("'ann' has no password, and signed@1.0.0 asks for a signature of each specification: work of "
                        + "this member would wait at its specification"),
                findings.warnings().stream().map(ProjectProblem::message).toList());
    }

    // -------------------------------------------------------------------------------------------- releases

    @Test
    void aRoleOfReleasesNeedsAMember() {
        releasing(false);
        factory.delivering.addAll(proposal().build().repositories());

        var problem = only(check(p -> p.workflow = "released@1.0.0"));

        assertEquals(SetupStep.PEOPLE, problem.step());
        assertEquals("Nobody approves as 'qa-lead', which released@1.0.0 requires for the sign-off of a release: name "
                + "a member who has this role", problem.message());
    }

    @Test
    void saysThatNothingCanBeReleasedWithoutPullRequests() {
        releasing(false);
        factory.people.people.add(new Person("quinn", false, false, Set.of("qa-lead"), true));
        Consumer<Proposal> named = p -> {
            p.workflow = "released@1.0.0";
            nameQuinn(p);
        };

        var without = check(named);
        factory.delivering.addAll(proposal().build().repositories());
        var with = check(named);

        assertEquals(List.of(), messages(without));
        assertEquals(
                List.of("released@1.0.0 signs off releases, and no repository of the project delivers pull requests: "
                        + "nothing can be released"),
                without.warnings().stream().map(ProjectProblem::message).toList());
        assertEquals(List.of(), with.warnings());
    }

    @Test
    void aRoleThatSignsReleasesNeedsAMemberWithAPassword() {
        releasing(true);
        factory.delivering.addAll(proposal().build().repositories());
        factory.people.people.add(new Person("quinn", false, false, Set.of("qa-lead"), false));

        var problem = only(check(p -> {
            p.workflow = "released@1.0.0";
            nameQuinn(p);
        }));

        assertEquals("released@1.0.0 asks for a signature as 'qa-lead', and 'quinn' cannot sign: a member who has this "
                + "role needs a password", problem.message());
    }

    @Test
    void automaticMergingNeedsAReviewerAndAVersionThatFits() {
        factory.reviewed();

        var lacking = messages(check(p -> p.automaticMerge = new ProposedAutomaticMerge(null, 1, null)));
        assertTrue(lacking.stream().anyMatch(message -> message.contains("'code'")), lacking.toString());

        var nobody = messages(check(p -> {
            p.riskClass = "low";
            p.workflow = "reviewed@1.0.0";
            p.approvers = Map.of("security", Set.of("dave"));
            p.automaticMerge = new ProposedAutomaticMerge(null, 0, null);
        }));
        assertTrue(nobody.stream().anyMatch(message -> message.startsWith("Nobody approves as 'code-owner', which "
                + "reviews")), nobody.toString());

        var invalid = messages(check(p -> {
            p.workflow = "reviewed@1.0.0";
            p.automaticMerge = new ProposedAutomaticMerge(null, 2, null);
        }));
        assertTrue(invalid.stream().anyMatch(message -> message.contains("tier 0 or tier 1")), invalid.toString());
    }

    @Test
    void automaticMergingWarnsOfEachRepositoryInWhichNothingMerges() {
        factory.reviewed();
        factory.delivering.addAll(Set.of("app", "web"));
        factory.named.add("web");

        var findings = check(p -> {
            p.workflow = "reviewed@1.0.0";
            p.repositories = Set.of("api", "app", "web");
            p.automaticMerge = new ProposedAutomaticMerge(null, 1, null);
        });

        assertEquals(List.of(), findings.problems());
        assertEquals(
                List.of("Nothing in the repository 'api' merges without a person: it delivers no pull requests",
                        "Nothing in the repository 'app' merges without a person: it names no checks that count"),
                findings.warnings().stream().map(ProjectProblem::message).toList());
        assertEquals(1, findings.settings().orElseThrow().automaticMerge().highestTier());
        assertEquals(100, findings.settings().orElseThrow().automaticMerge().reviewShare());
    }

    private static void nameQuinn(Proposal proposal) {
        proposal.members = new java.util.HashSet<>(proposal.members);
        proposal.members.add("quinn");
        proposal.approvers = new java.util.HashMap<>(proposal.approvers);
        proposal.approvers.put("qa-lead", Set.of("quinn"));
    }

    /** simple@2.0.0 whose releases a QA lead signs off, as released@1.0.0 beside it. */
    private void releasing(boolean signature) {
        var released = new dev.asf.projectworkflow.core.domain.model.WorkflowDefinition(
                new dev.asf.platform.kernel.WorkflowRef("released", "1.0.0"), factory.simple.stages(),
                factory.simple.result(), factory.simple.feedbackTo(), null,
                new dev.asf.projectworkflow.core.domain.model.ReleaseRules(List.of("qa-lead"), signature, false));
        factory.files = List.of(
                ProjectFixtures.Factory.file(factory.simple), ProjectFixtures.Factory.file(released));
    }

    /** simple@2.0.0 with signed gates, as signed@1.0.0 beside it. */
    private void signing() {
        var stages = factory.simple.stages().stream()
                .map(stage -> stage.gate() == null
                        ? stage
                        : new dev.asf.projectworkflow.core.domain.model.Stage(
                                stage.id(), stage.agentRole(), stage.rework(),
                                new dev.asf.projectworkflow.core.domain.model.Gate(
                                        stage.gate().returnTo(), stage.gate().approvers(), true),
                                stage.exit(), stage.tasks()))
                .toList();
        var signed = new dev.asf.projectworkflow.core.domain.model.WorkflowDefinition(
                new dev.asf.platform.kernel.WorkflowRef("signed", "1.0.0"), stages, factory.simple.result(),
                factory.simple.feedbackTo());
        factory.files = List.of(
                ProjectFixtures.Factory.file(factory.simple), ProjectFixtures.Factory.file(signed));
    }

    private Project existing(String... repositories) {
        var settings = factory.checks()
                .checkNew("payments", proposal().with(p -> p.repositories = Set.of(repositories)).build())
                .settings()
                .orElseThrow();
        factory.projects.add(Project.createNew(PAYMENTS, settings, "olga"));
        return factory.projects.find(PAYMENTS).orElseThrow();
    }

    private ProjectFindings check(Consumer<Proposal> change) {
        return factory.checks().checkNew(new ProjectKey("new").value(), proposal().with(change).build());
    }

    private static ProjectProblem only(ProjectFindings findings) {
        assertEquals(1, findings.problems().size(), findings.problems().toString());
        return findings.problems().getFirst();
    }

    private static List<String> messages(ProjectFindings findings) {
        return findings.problems().stream().map(ProjectProblem::message).toList();
    }
}
