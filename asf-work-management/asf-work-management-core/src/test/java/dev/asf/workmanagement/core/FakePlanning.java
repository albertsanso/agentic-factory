package dev.asf.workmanagement.core;

import dev.asf.execution.api.SandboxApi;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Gate;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.domain.model.CriterionCoverage;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.Proposal;
import dev.asf.workmanagement.core.domain.model.ScopeChange;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.CoverageRepository;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The project {@code shop} with the repositories {@code api} and {@code app}, in memory. Ann and Bob may submit to it. A
 * transaction that throws leaves everything as it was, as far as numbers of work items go; the database is tested apart.
 */
public class FakePlanning
        implements RequirementRepository, IterationRepository, PlanningTransactions, CoverageRepository,
                WorkItemRepository, dev.asf.workmanagement.core.domain.port.ProductionRepository {

    public final Map<Integer, Requirement> requirements = new TreeMap<>();
    public final Map<WorkItemId, WorkItem> workItems = new LinkedHashMap<>();
    public final Map<UUID, Intent> intents = new HashMap<>();
    public final Map<WorkItemId, Map<String, CriterionCoverage>> coverage = new HashMap<>();
    public final Set<String> submitters = new HashSet<>(Set.of("ann", "bob"));
    public final Set<String> repositories = new HashSet<>(Set.of("api", "app"));
    public WorkflowRef workflow = new WorkflowRef("simple", "2.0.0");
    public Clock clock = Clock.fixed(Instant.parse("2026-12-24T10:00:00Z"), ZoneOffset.UTC);
    /** Creating the work item after this many fails, or none if it is below 0. */
    public int failAfter = -1;

    public final Map<Integer, Iteration> iterations = new TreeMap<>();
    /** How the project iterates; null for continuous flow. */
    public ProjectView.Iterations iterating;
    /** What the workflow says about iterations, or null. */
    public CompiledWorkflow.Iterations rules;
    /** The approver roles of each user in the project. */
    public final Map<String, Set<String>> roles = new HashMap<>();

    /** The version that waits for the project, which it takes on when asked to; or null. */
    public WorkflowRef waiting;

    private int numbers;
    private int iterationNumbers;

    public final Projects projectApi = new Projects() {
        @Override
        public ProjectView ofRepository(String repository) {
            return view(repositories.contains(repository) ? "shop" : ProjectView.DEFAULT);
        }

        @Override
        public Optional<ProjectView> find(String key) {
            return Set.of("shop", ProjectView.DEFAULT).contains(key) ? Optional.of(view(key)) : Optional.empty();
        }

        @Override
        public ProjectAccess accessOf(String user) {
            return ProjectAccess.EVERY;
        }

        @Override
        public boolean maySubmit(String user, String project) {
            return submitters.contains(user);
        }

        @Override
        public Set<String> approverRolesOf(String user, String project) {
            return roles.getOrDefault(user, Set.of());
        }

        @Override
        public void settleWorkflow(String project) {
            if (waiting != null) {
                workflow = waiting;
                waiting = null;
            }
        }

        @Override
        public Set<String> riskClassesInUse() {
            return Set.of();
        }
    };

    /** {@code simple@2.0.0} writes a specification, and no other version does. */
    public final Workflows workflowApi = new Workflows() {
        @Override
        public CompiledWorkflow current() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CompiledWorkflow> current(WorkKind kind) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<CompiledWorkflow> find(WorkflowRef ref) {
            var specify = new Stage(
                    "specify", "analyst", null, new Gate("specify", Map.of("requester", new RiskTier(0))));
            var implement = new Stage("implement", "coder");
            return Optional.of(new CompiledWorkflow(
                    ref.name(),
                    ref.version(),
                    ref.version().startsWith("2") ? List.of(specify, implement) : List.of(implement),
                    CompiledWorkflow.Result.CHANGE,
                    null,
                    rules));
        }
    };

    public final SandboxApi sandboxes = (SandboxApi) Proxy.newProxyInstance(
            SandboxApi.class.getClassLoader(), new Class<?>[] {SandboxApi.class}, (_, method, _) -> {
                if (method.getName().equals("repositories")) {
                    return List.of("api");
                }
                throw new UnsupportedOperationException(method.getName());
            });

    private ProjectView view(String key) {
        return new ProjectView(
                key, key, null, workflow, null, null, Map.of(), key.equals("shop") ? iterating : null);
    }

    public PlannedProjects projects() {
        return new PlannedProjects(projectApi, workflowApi, new BigDecimal(30));
    }

    public Backlogs backlogs() {
        return new Backlogs(this, this);
    }

    public RequirementWorkStarter starter() {
        return new RequirementWorkStarter(this, backlogs(), projects(), clock);
    }

    public IterationPlans plans() {
        return new IterationPlans(this, starter(), sandboxes);
    }

    public IterationEnds ends() {
        return new IterationEnds(this, this, clock);
    }

    public ProjectView shop() {
        return view("shop");
    }

    public Requirement add(Requirement requirement) {
        requirements.put(requirement.number(), requirement);
        return requirement;
    }

    /** Plays the end of a work item, with tests for the criteria {@code covered}. */
    public void finish(WorkItem workItem, String... covered) {
        workItem.merged();
        var criteria = new HashMap<String, CriterionCoverage>();
        for (var id : workItem.requirement().criteria()) {
            var isCovered = List.of(covered).contains(id);
            criteria.put(id, new CriterionCoverage(isCovered, isCovered ? List.of("Test#" + id) : List.of()));
        }
        record(workItem.id(), criteria);
    }

    public WorkItem workOf(int requirement, String slice) {
        return workItems.values().stream()
                .filter(item -> item.requirement().requirement() == requirement
                        && item.requirement().slice().equals(slice)
                        && item.status() != WorkItemStatus.CANCELLED)
                .reduce((_, last) -> last)
                .orElse(null);
    }

    @Override
    public <T> T inProject(String project, Supplier<T> work) {
        var items = Map.copyOf(workItems);
        var before = Map.copyOf(iterations);
        var idle = requirements.values().stream().filter(one -> one.inForce() == null).toList();
        try {
            return work.get();
        } catch (RuntimeException e) {
            workItems.keySet().retainAll(items.keySet());
            iterations.clear();
            iterations.putAll(before);
            idle.forEach(Requirement::release);
            throw e;
        }
    }

    public final List<ScopeChange> changes = new ArrayList<>();

    @Override
    public void save(ScopeChange change) {
        changes.removeIf(known -> known.iteration() == change.iteration() && known.id() == change.id());
        changes.add(change);
    }

    @Override
    public List<ScopeChange> changes(String project, int iteration) {
        return changes.stream()
                .filter(change -> change.iteration() == iteration)
                .map(change -> ScopeChange.createExisting(
                        change.project(), change.iteration(), change.id(), change.requirement(), change.from(),
                        change.to(), change.cancels(), change.submission(), change.status()))
                .sorted(Comparator.comparing(ScopeChange::id))
                .toList();
    }

    @Override
    public List<ScopeChange> submittedChanges() {
        return changes.stream().filter(ScopeChange::open).toList();
    }

    public ScopeChanges scopeChanges() {
        return new ScopeChanges(this, this, this, plans(), starter());
    }

    public final Map<WorkItemId, Proposal> proposed = new LinkedHashMap<>();

    @Override
    public void save(Proposal proposal) {
        proposed.put(proposal.id(), proposal);
    }

    @Override
    public Optional<Proposal> findProposal(WorkItemId id) {
        return Optional.ofNullable(proposed.get(id));
    }

    @Override
    public List<Proposal> proposals(String project, int iteration) {
        return List.copyOf(proposed.values()).reversed().stream()
                .filter(one -> one.iteration() == iteration)
                .toList();
    }

    public final Map<Integer, IterationReport> reports = new HashMap<>();

    @Override
    public void saveReport(String project, int number, IterationReport report) {
        reports.put(number, report);
    }

    @Override
    public Optional<IterationReport> findReport(String project, int number) {
        return Optional.ofNullable(reports.get(number));
    }

    @Override
    public List<UnplannedWork> unplanned(String project, Instant from, Instant until) {
        return workItems.values().stream()
                .filter(item -> item.requirement() == null)
                .filter(item -> !item.receivedAt().isBefore(from) && item.receivedAt().isBefore(until))
                .map(item -> new UnplannedWork(
                        item.id(), item.description(), intents.get(item.intentId()).requester(), item.urgentReason(),
                        item.status()))
                .toList();
    }

    @Override
    public int nextIteration(String project) {
        return ++iterationNumbers;
    }

    @Override
    public void save(Iteration iteration) {
        iterations.put(iteration.number(), Iteration.createExisting(iteration.state()));
    }

    @Override
    public Optional<Iteration> findIteration(String project, int number) {
        return Optional.ofNullable(iterations.get(number)).map(found -> Iteration.createExisting(found.state()));
    }

    @Override
    public List<Iteration> iterations(String project) {
        return iterations.values().stream()
                .map(found -> Iteration.createExisting(found.state()))
                .toList()
                .reversed();
    }

    @Override
    public List<Iteration> submitted() {
        return iterations("shop").stream().filter(one -> one.status() == IterationStatus.SUBMITTED).toList();
    }

    @Override
    public List<Iteration> active() {
        return iterations("shop").stream()
                .filter(one -> one.status() == IterationStatus.ACTIVE)
                .toList();
    }

    @Override
    public List<Iteration> overdue(Instant now) {
        return iterations("shop").stream()
                .filter(one -> one.status() == IterationStatus.ACTIVE && !one.endsAt().isAfter(now))
                .toList();
    }

    @Override
    public int nextNumber(String project) {
        return ++numbers;
    }

    @Override
    public void save(Requirement requirement) {
        requirements.put(requirement.number(), requirement);
    }

    @Override
    public Optional<Requirement> find(String project, int number) {
        return Optional.ofNullable(requirements.get(number));
    }

    @Override
    public List<Requirement> all(String project) {
        return List.copyOf(requirements.values());
    }

    @Override
    public List<RequirementWork> work(String project) {
        return workItems.values().stream()
                .filter(item -> item.requirement() != null)
                .map(item -> new RequirementWork(
                        item.id(),
                        item.requirement(),
                        item.description().lines().findFirst().orElse(""),
                        item.status(),
                        coverage.getOrDefault(item.id(), Map.of()),
                        deployed.containsKey(item.id()),
                        deployed.get(item.id())))
                .toList();
    }

    /** The release in which each work item first reached production. */
    public final Map<WorkItemId, String> deployed = new HashMap<>();

    @Override
    public List<Produced> deployed(Instant from, Instant until) {
        return List.of();
    }

    @Override
    public void record(java.util.Collection<WorkItemId> items, String version, Instant at) {
        items.forEach(item -> deployed.putIfAbsent(item, version));
    }

    @Override
    public void record(WorkItemId workItemId, Map<String, CriterionCoverage> found) {
        coverage.putIfAbsent(workItemId, found);
    }

    @Override
    public void create(Intent intent, WorkItem workItem) {
        if (failAfter >= 0 && workItems.size() >= failAfter) {
            throw new IllegalStateException("The database is gone");
        }
        intents.put(intent.id(), intent);
        workItems.put(workItem.id(), workItem);
    }

    @Override
    public void create(Intent intent, WorkItem workItem, Runnable alongside) {
        create(intent, workItem);
        alongside.run();
    }

    @Override
    public Optional<WorkItem> find(WorkItemId id) {
        return Optional.ofNullable(workItems.get(id));
    }

    @Override
    public Optional<String> findRequester(UUID intentId) {
        return Optional.ofNullable(intents.get(intentId)).map(Intent::requester);
    }

    @Override
    public boolean update(WorkItemId id, Consumer<WorkItem> change) {
        find(id).ifPresent(change);
        return workItems.containsKey(id);
    }
}
