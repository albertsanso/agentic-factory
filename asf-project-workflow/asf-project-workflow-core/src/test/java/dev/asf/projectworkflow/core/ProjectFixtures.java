package dev.asf.projectworkflow.core;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.governance.api.PolicyDemands;
import dev.asf.governance.api.PolicyDemands.RiskClass;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Exit;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.IterationRules;
import dev.asf.projectworkflow.core.domain.model.Person;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectBudget;
import dev.asf.projectworkflow.core.domain.model.ProjectDraft;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkKind;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.port.WorkflowDraftRepository;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublicationRepository;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectDraftRepository;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Projects and people of the tests. */
public final class ProjectFixtures {

    public static final ProjectKey PAYMENTS = new ProjectKey("payments");
    public static final WorkflowRef SIMPLE = new WorkflowRef("simple", "2.0.0");

    private ProjectFixtures() {}

    /** Members ann and bob; bob approves as code owner. */
    public static ProjectSettings settings(String... repositories) {
        return new ProjectSettings(
                "Payments",
                "high",
                SIMPLE,
                Set.of(repositories),
                Set.of("ann", "bob"),
                Map.of("code-owner", Set.of("bob")),
                Map.of(),
                ProjectBudget.DEFAULTS);
    }

    /** As the users file: requesters ann, bob, carol and dave, the operator olga and the auditor adam. */
    public static class InMemoryPeople implements People {

        public final List<Person> people = new ArrayList<>(List.of(
                new Person("adam", true, false, Set.of(), true),
                new Person("ann", false, false, Set.of(), true),
                new Person("bob", false, false, Set.of("code-owner", "security"), true),
                new Person("carol", false, false, Set.of("code-owner"), true),
                new Person("dave", false, false, Set.of("security"), true),
                new Person("olga", true, true, Set.of("security"), true)));

        @Override
        public Optional<Person> find(String name) {
            return people.stream().filter(person -> person.name().equals(name)).findFirst();
        }

        @Override
        public List<Person> all() {
            return people;
        }
    }

    public static class InMemoryProjects implements ProjectRepository {

        private final Map<String, Project> projects = new TreeMap<>();

        /** What the handlers recorded. */
        public final List<Object> events = new ArrayList<>();

        @Override
        public Saved add(Project project) {
            return projects.containsKey(project.key().value()) ? Saved.KEY_TAKEN : store(project, 1);
        }

        @Override
        public Saved update(Project project) {
            return projects.get(project.key().value()).revision() == project.revision()
                    ? store(project, project.revision() + 1)
                    : Saved.OUTDATED;
        }

        private Saved store(Project project, int revision) {
            for (var repository : project.settings().repositories()) {
                if (findByRepository(repository).filter(other -> !other.key().equals(project.key())).isPresent()) {
                    return Saved.REPOSITORY_TAKEN;
                }
            }
            events.addAll(project.getEvents());
            projects.put(
                    project.key().value(),
                    Project.createExisting(project.key(), project.settings(), revision, project.next()));
            return Saved.SAVED;
        }

        @Override
        public Optional<Project> find(ProjectKey key) {
            return Optional.ofNullable(projects.get(key.value()))
                    .map(p -> Project.createExisting(p.key(), p.settings(), p.revision(), p.next()));
        }

        @Override
        public Optional<Project> findByRepository(String repository) {
            return projects.values().stream()
                    .filter(project -> project.settings().repositories().contains(repository))
                    .findFirst();
        }

        @Override
        public List<Project> all() {
            return List.copyOf(projects.values());
        }

        @Override
        public Set<ProjectKey> ofMember(String user) {
            return projects.values().stream()
                    .filter(project -> project.settings().members().contains(user))
                    .map(Project::key)
                    .collect(Collectors.toSet());
        }
    }

    public static class InMemoryPublications implements WorkflowPublicationRepository {

        public final Map<WorkflowRef, WorkflowPublication> publications = new java.util.LinkedHashMap<>();

        @Override
        public Optional<WorkflowPublication> find(WorkflowRef ref) {
            return Optional.ofNullable(publications.get(ref));
        }

        @Override
        public List<WorkflowPublication> all() {
            return List.copyOf(publications.values());
        }
    }

    public static class InMemoryWorkflowDrafts implements WorkflowDraftRepository {

        public final Map<String, WorkflowDraft> drafts = new TreeMap<>();

        @Override
        public Optional<WorkflowDraft> find(String name) {
            return Optional.ofNullable(drafts.get(name));
        }

        @Override
        public List<WorkflowDraft> all() {
            return List.copyOf(drafts.values());
        }

        @Override
        public boolean save(WorkflowDraft draft) {
            var stored = drafts.get(draft.name());
            if ((stored == null ? 0 : stored.revision()) != draft.revision() - 1) {
                return false;
            }
            drafts.put(draft.name(), draft);
            return true;
        }

        @Override
        public void delete(String name) {
            drafts.remove(name);
        }
    }

    public static class InMemoryDrafts implements ProjectDraftRepository {

        public final Map<String, ProjectDraft> drafts = new TreeMap<>();

        @Override
        public Optional<ProjectDraft> find(ProjectKey key) {
            return Optional.ofNullable(drafts.get(key.value()));
        }

        @Override
        public boolean save(ProjectDraft draft) {
            drafts.put(draft.key().value(), draft);
            return true;
        }

        @Override
        public void delete(ProjectKey key) {
            drafts.remove(key.value());
        }

        @Override
        public List<ProjectKey> keys() {
            return drafts.keySet().stream().map(ProjectKey::new).toList();
        }
    }

    /**
     * Everything that the rules about projects depend on, as an installation with the shipped policy: code owners from
     * tier 2 and security from tier 3 on, and for the class high from 1 and 2 on, with a specification and checks.
     */
    public static class Factory {

        public final InMemoryProjects projects = new InMemoryProjects();
        public final InMemoryPeople people = new InMemoryPeople();
        public List<String> repositories = List.of("api", "app", "web");
        public Set<String> measured = Set.of();
        public Set<String> tested = Set.of();
        public PolicyDemands policy = new PolicyDemands(
                "1.1.0",
                Map.of("code-owner", new RiskTier(2), "security", new RiskTier(3)),
                List.of(
                        new RiskClass("low", Map.of(), false, Set.of()),
                        new RiskClass(
                                "high",
                                Map.of("code-owner", new RiskTier(1), "security", new RiskTier(2)),
                                true,
                                Set.of(QualityCheck.SECRETS))),
                List.of("1.1.0"));

        public final WorkflowDefinition plain = new WorkflowDefinition(
                new WorkflowRef("plain", "1.0.0"), List.of(new Stage("implement", "coder")));
        public final WorkflowDefinition simple = simple("2.0.0", null);
        public final WorkflowDefinition covered = simple("3.0.0", 80);

        /** As simple, for projects that must work in iterations, whose scope a product owner approves. */
        public final WorkflowDefinition boxed = new WorkflowDefinition(
                new WorkflowRef("boxed", "1.0.0"), simple.stages(), simple.result(), null,
                new IterationRules(true, List.of("product-owner"), List.of("product-owner", "security")));

        /** As simple, and tested end to end. */
        public final WorkflowDefinition endToEnd = new WorkflowDefinition(
                new WorkflowRef("simple", "4.0.0"),
                List.of(
                        simple.stages().get(0),
                        simple.stages().get(1),
                        new Stage("test", "tester", new Rework("implement", 3),
                                new Gate("implement", Map.of("code-owner", new RiskTier(2))),
                                new Exit(List.of("secrets", "tests", "end-to-end"), "high", null))));

        /** The versions with a file; all of {@code published} have been published. */
        public List<DeclaredWorkflow> files = List.of(file(plain), file(simple));

        public final List<WorkflowDefinition> published = new ArrayList<>(List.of(plain, simple, covered, boxed, endToEnd));

        private static WorkflowDefinition simple(String version, Integer coverage) {
            return new WorkflowDefinition(
                    new WorkflowRef("simple", version),
                    List.of(
                            new Stage("specify", "analyst", null,
                                    new Gate("specify", Map.of("requester", RiskTier.LOWEST))),
                            new Stage("implement", "coder"),
                            new Stage("test", "tester", new Rework("implement", 3),
                                    new Gate("implement", Map.of("code-owner", new RiskTier(2))),
                                    new Exit(List.of("secrets", "tests"), "high", coverage))));
        }

        public static DeclaredWorkflow file(WorkflowDefinition definition) {
            return new DeclaredWorkflow(
                    definition.ref() + ".yaml", definition.ref().name(), definition.ref().version(),
                    definition.stages(), definition.result().text(), null,
                    new WorkflowDescription("Title of " + definition.ref(), "For tests."), definition.iterations(),
                    definition.release());
        }

        /** The configured agent roles; a test can take one away. */
        public Set<String> agents = Set.of("analyst", "coder", "tester", "reviewer");

        /** The repositories whose settings name the checks that count. */
        public Set<String> named = new HashSet<>();

        /**
         * reviewed@1.0.0, with every check that automatic merging needs and a last stage that only judges, which this
         * adds to the versions that projects can choose.
         */
        public WorkflowDefinition reviewed() {
            var reviewed = new WorkflowDefinition(
                    new WorkflowRef("reviewed", "1.0.0"),
                    List.of(
                            simple.stages().get(0),
                            simple.stages().get(1),
                            new Stage("test", "tester", new Rework("implement", 3), null,
                                    new Exit(List.of("secrets", "code", "dependencies", "tests"), "high", null)),
                            new Stage("review", "reviewer", new Rework("implement", 3), null,
                                    new Exit(List.of(), "high", null))));
            published.add(reviewed);
            files = new ArrayList<>(files);
            files.add(file(reviewed));
            return reviewed;
        }

        public AgentRoles roles() {
            return new AgentRoles(agents, Set.of("coder", "tester"), Set.of("analyst"), Set.of());
        }

        public WorkflowCatalogue catalogue() {
            return new WorkflowCatalogue(
                    files,
                    roles(),
                    Map.of(WorkKind.INTENT, "simple", WorkKind.REVIEW, "review", WorkKind.TESTS, "tests"),
                    "here");
        }

        public WorkflowDefinitionRepository definitions() {
            return new WorkflowDefinitionRepository() {
                @Override
                public Optional<WorkflowDefinition> find(WorkflowRef ref) {
                    return published.stream().filter(definition -> definition.ref().equals(ref)).findFirst();
                }

                @Override
                public List<String> versions(String name) {
                    return published.stream()
                            .map(WorkflowDefinition::ref)
                            .filter(ref -> ref.name().equals(name))
                            .map(WorkflowRef::version)
                            .toList();
                }

                @Override
                public void add(List<WorkflowDefinition> definitions) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        /** Names the repositories, or fails if there are none to name. */
        public SandboxApi sandboxes() {
            return (SandboxApi) java.lang.reflect.Proxy.newProxyInstance(
                    SandboxApi.class.getClassLoader(), new Class<?>[] {SandboxApi.class}, (_, method, _) -> {
                        if (!method.getName().equals("repositories")) {
                            throw new UnsupportedOperationException(method.getName());
                        }
                        if (repositories == null) {
                            throw new SandboxException(SandboxException.Reason.UNAVAILABLE, "down");
                        }
                        return repositories;
                    });
        }

        public final InMemoryPublications publications = new InMemoryPublications();

        public ChoosableVersions versions() {
            return new ChoosableVersions(
                    catalogue(), definitions(), publications, new WorkflowDefinitionCheck(roles()));
        }

        public ProjectChecks checks() {
            return new ProjectChecks(
                    projects, versions(), definitions(), people, () -> policy, sandboxes(), name -> measured.contains(name),
                    name -> tested.contains(name), delivery(), roles());
        }

        /** The repositories whose changes become pull requests. */
        public Set<String> delivering = new HashSet<>();

        private ChangeDeliveryApi delivery() {
            return (ChangeDeliveryApi) java.lang.reflect.Proxy.newProxyInstance(
                    ChangeDeliveryApi.class.getClassLoader(), new Class<?>[] {ChangeDeliveryApi.class},
                    (_, method, arguments) -> {
                        return switch (method.getName()) {
                            case "delivers" -> delivering.contains((String) arguments[0]);
                            case "namesChecks" -> named.contains((String) arguments[0]);
                            default -> throw new UnsupportedOperationException(method.getName());
                        };
                    });
        }

        public ProjectReader reader() {
            return new ProjectReader(checks(), versions(), definitions(), () -> policy);
        }
    }

    /** Two weeks, 60 hours of review and 800 dollars, of which a work item takes 180 minutes and 40 dollars. */
    public static ProposedIterations timeboxed() {
        return new ProposedIterations(
                "timeboxed", 2, new BigDecimal(60), new BigDecimal(800), 180, new BigDecimal(40));
    }

    /** What the checks accept for a new project in {@link Factory}: bob owns the code and dave approves for security. */
    public static Proposal proposal() {
        return new Proposal();
    }

    public static final class Proposal {
        public String name = "Payments";
        public String riskClass = "high";
        public String workflow = "simple@2.0.0";
        public Set<String> repositories = Set.of("api");
        public Set<String> members = Set.of("ann", "bob", "dave");
        public Map<String, Set<String>> approvers = Map.of("code-owner", Set.of("bob"), "security", Set.of("dave"));
        public Map<String, Integer> approvals = Map.of();
        public BigDecimal workItemBudget;
        public BigDecimal runBudget;
        public ProposedIterations iterations;
        public ProposedAutomaticMerge automaticMerge;

        public Proposal with(java.util.function.Consumer<Proposal> change) {
            change.accept(this);
            return this;
        }

        public ProposedProject build() {
            return new ProposedProject(
                    name, riskClass, workflow, repositories, members, approvers, approvals, workItemBudget, runBudget,
                    iterations, automaticMerge);
        }
    }
}
