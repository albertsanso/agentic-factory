package dev.asf.projectworkflow.core;

import static dev.asf.projectworkflow.core.SetupStep.BASICS;
import static dev.asf.projectworkflow.core.SetupStep.ITERATIONS;
import static dev.asf.projectworkflow.core.SetupStep.PEOPLE;
import static dev.asf.projectworkflow.core.SetupStep.TEMPLATE;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.execution.api.SandboxApi;
import dev.asf.governance.api.ActivePolicy;
import dev.asf.governance.api.PolicyDemands;
import dev.asf.governance.api.PolicyDemands.RiskClass;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.AutomaticMerge;
import dev.asf.projectworkflow.core.domain.model.IterationSettings;
import dev.asf.projectworkflow.core.domain.model.Person;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectBudget;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.quality.api.CoverageSupport;
import dev.asf.quality.api.EndToEndSupport;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Every rule about the settings of a project. The setup asks it before anything is saved, saving asks it again, and a
 * project that exists is asked what it lacks by now.
 */
public class ProjectChecks {

    /** The approver role whose members review what merged without a person: they decide about tier 2 too. */
    private static final String REVIEWER = "code-owner";

    private final ProjectRepository projects;
    private final ChoosableVersions versions;
    private final WorkflowDefinitionRepository published;
    private final People people;
    private final ActivePolicy policy;
    private final SandboxApi sandboxes;
    private final CoverageSupport coverage;
    private final EndToEndSupport endToEnd;
    private final ChangeDeliveryApi delivery;
    private final AgentRoles roles;

    public ProjectChecks(
            ProjectRepository projects,
            ChoosableVersions versions,
            WorkflowDefinitionRepository published,
            People people,
            ActivePolicy policy,
            SandboxApi sandboxes,
            CoverageSupport coverage,
            EndToEndSupport endToEnd,
            ChangeDeliveryApi delivery,
            AgentRoles roles) {
        this.projects = projects;
        this.versions = versions;
        this.published = published;
        this.people = people;
        this.policy = policy;
        this.sandboxes = sandboxes;
        this.coverage = coverage;
        this.endToEnd = endToEnd;
        this.delivery = delivery;
        this.roles = roles;
    }

    /**
     * Of a project that does not exist yet.
     *
     * @throws dev.asf.execution.api.SandboxException if the repositories cannot be asked for
     */
    public ProjectFindings checkNew(String key, ProposedProject proposed) {
        var problems = new ArrayList<ProjectProblem>();
        try {
            var valid = new ProjectKey(key == null ? "" : key);
            if (valid.isDefault()) {
                problems.add(new ProjectProblem(
                        BASICS, "The key 'default' is that of the project of everything that has no other one"));
            } else if (projects.find(valid).isPresent()) {
                problems.add(new ProjectProblem(BASICS, "There is a project '%s' already".formatted(key), true));
            }
        } catch (IllegalArgumentException e) {
            problems.add(new ProjectProblem(BASICS, e.getMessage()));
        }
        return check(problems, null, proposed);
    }

    /**
     * Of other settings for a project that exists. It can keep a workflow version whose file is gone.
     *
     * @throws dev.asf.execution.api.SandboxException if the repositories cannot be asked for
     */
    public ProjectFindings checkChange(Project existing, ProposedProject proposed) {
        return check(new ArrayList<>(), existing, proposed);
    }

    /** What keeps the project from being saved as it is now, apart from its repositories, and what a setup warns of. */
    public ProjectFindings lacks(Project project) {
        var warnings = new ArrayList<ProjectProblem>();
        var workflow = project.settings().workflow();
        if (versions.find(workflow).isEmpty()) {
            warnings.add(new ProjectProblem(TEMPLATE, noLongerChosen(workflow)));
        }
        return following(project, published.find(workflow), warnings);
    }

    /** What would keep the project from following this definition, which need not be published. */
    public ProjectFindings checkFollowing(Project project, WorkflowDefinition definition) {
        return following(project, Optional.of(definition), new ArrayList<>());
    }

    private ProjectFindings following(
            Project project, Optional<WorkflowDefinition> workflow, List<ProjectProblem> warnings) {
        var problems = new ArrayList<ProjectProblem>();
        var settings = project.settings();
        var demands = policy.demands();
        var riskClass = riskClass(demands, settings.riskClass(), problems);
        workflow.ifPresent(definition -> {
            fit(riskClass, definition, problems);
            coverage(definition, settings.repositories(), problems);
            endToEnd(definition, settings.repositories(), problems);
        });
        approvals(demands, riskClass, workflow, settings.approvals(), problems);
        var approving = approving(settings.members(), settings.approvers(), problems);
        approvers(demands, riskClass, workflow, settings.approvals(), approving, problems, warnings);
        workflow.ifPresent(definition -> {
            iterates(settings.iterations() != null, definition, problems);
            scopeApprovers(settings.iterations() != null, definition, approving, problems, warnings);
            releaseApprovers(definition, settings.repositories(), approving, problems, warnings);
            signers(demands, riskClass, definition, settings.approvals(), settings.iterations() != null,
                    settings.members(), approving, problems, warnings);
        });
        automaticMerging(
                settings.automaticMerge(), workflow, settings.repositories(), approving, problems, warnings);
        return new ProjectFindings(
                problems, warnings, problems.isEmpty() ? Optional.of(settings) : Optional.empty());
    }

    private ProjectFindings check(List<ProjectProblem> problems, Project existing, ProposedProject proposed) {
        var warnings = new ArrayList<ProjectProblem>();
        var demands = policy.demands();
        if (proposed.name() == null
                || proposed.name().isBlank()
                || proposed.name().length() > ProjectSettings.MAX_NAME) {
            problems.add(new ProjectProblem(
                    BASICS, "A project needs a name of at most %d characters".formatted(ProjectSettings.MAX_NAME)));
        }
        var riskClass = riskClass(demands, proposed.riskClass(), problems);
        budget(proposed.workItemBudgetUsd(), "of a work item", problems);
        budget(proposed.runBudgetUsd(), "of a run", problems);

        var workflow = workflow(existing, proposed.workflow(), problems, warnings);
        workflow.ifPresent(definition -> fit(riskClass, definition, problems));
        var approvals = tiers(proposed.approvals(), problems);
        approvals(demands, riskClass, workflow, approvals, problems);

        repositories(existing, proposed.repositories(), problems);
        workflow.ifPresent(definition -> {
            coverage(definition, proposed.repositories(), problems);
            endToEnd(definition, proposed.repositories(), problems);
        });
        var approving = approving(proposed.members(), proposed.approvers(), problems);
        approvers(demands, riskClass, workflow, approvals, approving, problems, warnings);
        var timeboxed = timeboxed(existing, proposed.iterations());
        var iterations = iterations(existing, proposed.iterations(), problems);
        workflow.ifPresent(definition -> {
            iterates(timeboxed, definition, problems);
            scopeApprovers(timeboxed, definition, approving, problems, warnings);
            releaseApprovers(definition, proposed.repositories(), approving, problems, warnings);
            signers(demands, riskClass, definition, approvals, timeboxed, proposed.members(), approving, problems,
                    warnings);
        });
        var merging = automaticMerge(existing, proposed.automaticMerge(), problems);
        automaticMerging(merging, workflow, proposed.repositories(), approving, problems, warnings);

        return new ProjectFindings(
                problems,
                warnings,
                problems.isEmpty()
                        ? settings(proposed, workflow.orElseThrow().ref(), approvals, iterations, merging, problems)
                        : Optional.empty());
    }

    /** The values check themselves too; what they refuse that nothing here has found is a problem all the same. */
    private static Optional<ProjectSettings> settings(
            ProposedProject proposed,
            WorkflowRef workflow,
            Map<String, RiskTier> approvals,
            IterationSettings iterations,
            AutomaticMerge merging,
            List<ProjectProblem> problems) {
        try {
            return Optional.of(new ProjectSettings(
                    proposed.name().strip(),
                    proposed.riskClass(),
                    workflow,
                    proposed.repositories(),
                    proposed.members(),
                    proposed.approvers(),
                    approvals,
                    new ProjectBudget(proposed.workItemBudgetUsd(), proposed.runBudgetUsd()),
                    iterations)
                    .withAutomaticMerge(merging));
        } catch (IllegalArgumentException e) {
            problems.add(new ProjectProblem(PEOPLE, e.getMessage()));
            return Optional.empty();
        }
    }

    /** What the project has after the change; null if people merge everything, and after a problem. */
    private static AutomaticMerge automaticMerge(
            Project existing, ProposedAutomaticMerge proposed, List<ProjectProblem> problems) {
        if (proposed == null) {
            return existing == null ? null : existing.settings().automaticMerge();
        }
        if (proposed.off()) {
            return null;
        }
        if (proposed.highestTier() == null) {
            problems.add(new ProjectProblem(PEOPLE, "Automatic merging needs the highest tier that merges"));
            return null;
        }
        try {
            return new AutomaticMerge(
                    proposed.highestTier(),
                    proposed.reviewShare() == null ? AutomaticMerge.WHOLE_SHARE : proposed.reviewShare());
        } catch (IllegalArgumentException e) {
            problems.add(new ProjectProblem(PEOPLE, e.getMessage()));
            return null;
        }
    }

    /**
     * Somebody must be able to review what merges, and a change of the allowed tier must be able to merge at all. A
     * repository in which nothing can is only named, as the others still can.
     */
    private void automaticMerging(
            AutomaticMerge merging,
            Optional<WorkflowDefinition> workflow,
            Set<String> repositories,
            Map<String, Set<String>> approving,
            List<ProjectProblem> problems,
            List<ProjectProblem> warnings) {
        if (merging == null) {
            return;
        }
        if (approving.getOrDefault(REVIEWER, Set.of()).isEmpty()) {
            problems.add(new ProjectProblem(
                    PEOPLE,
                    "Nobody approves as '%s', which reviews what merges without a person: name a member who has this role"
                            .formatted(REVIEWER)));
        }
        workflow.ifPresent(definition -> AutomaticMergeFit.lacking(definition, merging.highestTier(), roles)
                .forEach(lacking -> problems.add(new ProjectProblem(
                        TEMPLATE, "Nothing of tier %d could merge without a person: %s"
                                .formatted(merging.highestTier(), lacking)))));
        for (var repository : new TreeSet<>(repositories)) {
            var reason = !delivery.delivers(repository)
                    ? "delivers no pull requests"
                    : !delivery.namesChecks(repository) ? "names no checks that count" : null;
            if (reason != null) {
                warnings.add(new ProjectProblem(
                        PEOPLE,
                        "Nothing in the repository '%s' merges without a person: it %s".formatted(repository, reason)));
            }
        }
    }

    private static boolean timeboxed(Project existing, ProposedIterations proposed) {
        return proposed == null
                ? existing != null && existing.settings().iterations() != null
                : ProposedIterations.TIMEBOXED.equals(proposed.mode());
    }

    /** Null for continuous flow, and after a problem. */
    private static IterationSettings iterations(
            Project existing, ProposedIterations proposed, List<ProjectProblem> problems) {
        if (proposed == null) {
            return existing == null ? null : existing.settings().iterations();
        }
        if (ProposedIterations.CONTINUOUS.equals(proposed.mode())) {
            return null;
        }
        if (!ProposedIterations.TIMEBOXED.equals(proposed.mode())) {
            problems.add(new ProjectProblem(ITERATIONS, "A project works in iterations that are timeboxed, or continuous"));
            return null;
        }
        var before = problems.size();
        if (proposed.weeks() == null || proposed.weeks() < 1 || proposed.weeks() > IterationSettings.MAX_WEEKS) {
            problems.add(new ProjectProblem(
                    ITERATIONS, "An iteration takes from 1 to %d weeks".formatted(IterationSettings.MAX_WEEKS)));
        }
        aboveZero(proposed.reviewHours(), "The review time of an iteration, in hours,", problems);
        aboveZero(proposed.agentBudgetUsd(), "The agent budget of an iteration", problems);
        aboveZero(
                proposed.reviewMinutesPerWorkItem() == null
                        ? null
                        : BigDecimal.valueOf(proposed.reviewMinutesPerWorkItem()),
                "The review time to expect of a work item, in minutes,",
                problems);
        if (proposed.costPerWorkItemUsd() != null) {
            aboveZero(proposed.costPerWorkItemUsd(), "The cost to expect of a work item", problems);
        }
        return problems.size() > before
                ? null
                : new IterationSettings(
                        proposed.weeks(),
                        proposed.reviewHours(),
                        proposed.agentBudgetUsd(),
                        proposed.reviewMinutesPerWorkItem(),
                        proposed.costPerWorkItemUsd());
    }

    private static void aboveZero(BigDecimal amount, String what, List<ProjectProblem> problems) {
        if (amount == null || amount.signum() <= 0) {
            problems.add(new ProjectProblem(ITERATIONS, what + " must be above zero"));
        }
    }

    private static void iterates(boolean timeboxed, WorkflowDefinition workflow, List<ProjectProblem> problems) {
        if (!timeboxed && workflow.iterations() != null && workflow.iterations().required()) {
            problems.add(new ProjectProblem(
                    ITERATIONS,
                    "%s requires iterations, so the project cannot work in continuous flow".formatted(workflow.ref())));
        }
        if (timeboxed && !workflow.specifies()) {
            problems.add(new ProjectProblem(
                    ITERATIONS,
                    ("%s has no stage that writes a specification, so nothing would link the requirements of an "
                                    + "iteration to tests: only continuous flow is possible")
                            .formatted(workflow.ref())));
        }
    }

    /** Who approves the scope of an iteration and its changes; in continuous flow there is none to approve. */
    private static void scopeApprovers(
            boolean timeboxed,
            WorkflowDefinition workflow,
            Map<String, Set<String>> approving,
            List<ProjectProblem> problems,
            List<ProjectProblem> warnings) {
        if (!timeboxed || workflow.iterations() == null) {
            return;
        }
        var rules = workflow.iterations();
        for (var role : new TreeSet<>(
                Stream.concat(rules.scopeApprovers().stream(), rules.changeApprovers().stream()).toList())) {
            if (approving.getOrDefault(role, Set.of()).isEmpty()) {
                problems.add(new ProjectProblem(
                        PEOPLE,
                        "Nobody approves as '%s', which %s requires for the scope of an iteration: name a member who has this role"
                                .formatted(role, workflow.ref())));
            }
        }
        for (var roles : List.of(rules.scopeApprovers(), rules.changeApprovers())) {
            var named = roles.stream()
                    .filter(role -> !approving.getOrDefault(role, Set.of()).isEmpty())
                    .toList();
            if (!eachHasTheirOwn(named, approving)) {
                warnings.add(new ProjectProblem(
                        PEOPLE,
                        "The scope of an iteration needs approvals as %s from different people, and too few are named"
                                .formatted(named.stream().map("'%s'"::formatted).collect(Collectors.joining(" and ")))));
                return;
            }
        }
    }

    /** Who signs off a release, and whether anything of the project can be released at all. */
    private void releaseApprovers(
            WorkflowDefinition workflow,
            Set<String> repositories,
            Map<String, Set<String>> approving,
            List<ProjectProblem> problems,
            List<ProjectProblem> warnings) {
        var release = workflow.release();
        if (release == null) {
            return;
        }
        for (var role : release.approvers()) {
            if (approving.getOrDefault(role, Set.of()).isEmpty()) {
                problems.add(new ProjectProblem(
                        PEOPLE,
                        "Nobody approves as '%s', which %s requires for the sign-off of a release: name a member who has this role"
                                .formatted(role, workflow.ref())));
            }
        }
        var named = release.approvers().stream()
                .filter(role -> !approving.getOrDefault(role, Set.of()).isEmpty())
                .toList();
        if (!eachHasTheirOwn(named, approving)) {
            warnings.add(new ProjectProblem(
                    PEOPLE,
                    "A release needs approvals as %s from different people, and too few are named"
                            .formatted(named.stream().map("'%s'"::formatted).collect(Collectors.joining(" and ")))));
        }
        if (repositories.stream().noneMatch(delivery::delivers)) {
            warnings.add(new ProjectProblem(
                    PEOPLE,
                    "%s signs off releases, and no repository of the project delivers pull requests: nothing can be released"
                            .formatted(workflow.ref())));
        }
    }

    /**
     * Each role that must sign needs a member with a password. Those of a signed gate after the last stage include what
     * the policy, the class and the project add to it. Members who submit work and cannot sign are only named.
     */
    private void signers(
            PolicyDemands policy,
            RiskClass riskClass,
            WorkflowDefinition workflow,
            Map<String, RiskTier> added,
            boolean timeboxed,
            Set<String> members,
            Map<String, Set<String>> approving,
            List<ProjectProblem> problems,
            List<ProjectProblem> warnings) {
        var roles = new TreeSet<String>();
        var specification = false;
        for (var stage : workflow.stages()) {
            var gate = stage.gate();
            if (gate == null || !gate.signature()) {
                continue;
            }
            if (gate.asksRequester()) {
                specification = true;
                continue;
            }
            roles.addAll(gate.approvers().keySet());
            if (stage.equals(workflow.stages().getLast())) {
                roles.addAll(ProjectFloor.ofPolicy(policy, riskClass).keySet());
                roles.addAll(added.keySet());
            }
        }
        var iterations = workflow.iterations();
        if (timeboxed && iterations != null && iterations.signature()) {
            roles.addAll(iterations.scopeApprovers());
            roles.addAll(iterations.changeApprovers());
        }
        if (workflow.release() != null && workflow.release().signature()) {
            roles.addAll(workflow.release().approvers());
        }
        if (roles.isEmpty() && !specification) {
            return;
        }
        var known = people.all().stream().collect(Collectors.toMap(Person::name, person -> person));
        for (var role : roles) {
            var holders = approving.getOrDefault(role, Set.of());
            // A role that nobody has is a problem of its own.
            if (!holders.isEmpty() && holders.stream().noneMatch(name -> known.get(name).canSign())) {
                problems.add(new ProjectProblem(
                        PEOPLE,
                        "%s asks for a signature as '%s', and %s cannot sign: a member who has this role needs a password"
                                .formatted(workflow.ref(), role, holders.stream()
                                        .sorted()
                                        .map("'%s'"::formatted)
                                        .collect(Collectors.joining(" and ")))));
            }
        }
        if (!specification) {
            return;
        }
        for (var member : new TreeSet<>(members)) {
            var person = known.get(member);
            // Auditors only read, so no work waits for their signature.
            if (person != null && !person.canSign() && (person.operator() || !person.everyProject())) {
                warnings.add(new ProjectProblem(
                        PEOPLE,
                        ("'%s' has no password, and %s asks for a signature of each specification: work of this member "
                                        + "would wait at its specification")
                                .formatted(member, workflow.ref())));
            }
        }
    }

    /** Null if there is none to go by, which is a problem. */
    private static RiskClass riskClass(PolicyDemands policy, String name, List<ProjectProblem> problems) {
        if (policy.classes().isEmpty()) {
            problems.add(new ProjectProblem(BASICS, "The active policy version %s defines no risk class: "
                            .formatted(policy.version())
                    + (policy.versionsWithClasses().isEmpty()
                            ? "a policy version with risk classes must be published and activated first"
                            : "a version with risk classes, such as %s, must be activated first"
                                    .formatted(policy.versionsWithClasses().getFirst()))));
            return null;
        }
        if (name == null || name.isBlank()) {
            problems.add(new ProjectProblem(BASICS, "A project needs a risk class"));
            return null;
        }
        var found = policy.riskClass(name);
        if (found.isEmpty()) {
            problems.add(new ProjectProblem(
                    BASICS,
                    "The active policy version %s does not define the risk class '%s'"
                            .formatted(policy.version(), name)));
        }
        return found.orElse(null);
    }

    private static void budget(BigDecimal amount, String what, List<ProjectProblem> problems) {
        if (amount != null && amount.signum() <= 0) {
            problems.add(new ProjectProblem(BASICS, "The budget %s must be above zero".formatted(what)));
        }
    }

    private Optional<WorkflowDefinition> workflow(
            Project existing, String name, List<ProjectProblem> problems, List<ProjectProblem> warnings) {
        var parts = name == null ? new String[0] : name.split("@", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            problems.add(new ProjectProblem(TEMPLATE, "A project needs a workflow version, such as simple@2.0.0"));
            return Optional.empty();
        }
        var ref = new WorkflowRef(parts[0], parts[1]);
        var declared = versions.find(ref);
        if (declared.isEmpty() && existing != null && existing.settings().workflow().equals(ref)) {
            warnings.add(new ProjectProblem(TEMPLATE, noLongerChosen(ref)));
            return published.find(ref);
        }
        if (declared.isEmpty()) {
            problems.add(new ProjectProblem(TEMPLATE, versions.refusal(ref)
                    .filter(_ -> versions.publication(ref).isPresent())
                    .orElseGet(() -> "No file defines the workflow version %s".formatted(ref))));
        } else if (declared.get().result() != WorkflowResult.CHANGE) {
            problems.add(new ProjectProblem(
                    TEMPLATE, "%s results in a %s and not in a change".formatted(ref, declared.get().result().text())));
            return Optional.empty();
        }
        return declared;
    }

    private String noLongerChosen(WorkflowRef ref) {
        return "%s: the project keeps this version, and it can no longer be chosen"
                .formatted(versions.refusal(ref).orElseGet(() -> "The file of %s is gone".formatted(ref)));
    }

    private static void fit(RiskClass riskClass, WorkflowDefinition workflow, List<ProjectProblem> problems) {
        if (riskClass != null) {
            ProjectFloor.lacking(riskClass, workflow)
                    .forEach(lacking -> problems.add(new ProjectProblem(TEMPLATE, lacking)));
        }
    }

    private static Map<String, RiskTier> tiers(Map<String, Integer> approvals, List<ProjectProblem> problems) {
        var tiers = new TreeMap<String, RiskTier>();
        new TreeMap<>(approvals).forEach((role, tier) -> {
            if (tier == null || tier < 1 || tier > RiskTier.HIGHEST.level()) {
                problems.add(new ProjectProblem(
                        TEMPLATE, "'%s' must be required from a tier from 1 to 3 on".formatted(role)));
            } else if (!ProjectSettings.isRole(role)) {
                problems.add(new ProjectProblem(
                        TEMPLATE, "'%s' is not an approver role in lower case, such as code-owner".formatted(role)));
            } else {
                tiers.put(role, new RiskTier(tier));
            }
        });
        return tiers;
    }

    /** A role from a higher tier on than it applies anyway would have no effect, and look as if it had. */
    private static void approvals(
            PolicyDemands policy,
            RiskClass riskClass,
            Optional<WorkflowDefinition> workflow,
            Map<String, RiskTier> added,
            List<ProjectProblem> problems) {
        var floor = workflow.map(definition -> ProjectFloor.approvals(policy, riskClass, definition))
                .orElseGet(() -> ProjectFloor.ofPolicy(policy, riskClass));
        added.forEach((role, tier) -> {
            var always = floor.get(role);
            if (always != null && !always.atLeast(tier)) {
                problems.add(new ProjectProblem(
                        TEMPLATE,
                        "The project names '%s' from %s on, but it is required from %s on: a project can only add approvals"
                                .formatted(role, tier, always)));
            }
        });
    }

    private void repositories(Project existing, Set<String> repositories, List<ProjectProblem> problems) {
        var configured = Set.copyOf(sandboxes.repositories());
        for (var repository : new TreeSet<>(repositories)) {
            if (!configured.contains(repository)) {
                // One that was taken out of the file stays until somebody removes it, so that other changes are possible.
                if (existing == null || !existing.settings().repositories().contains(repository)) {
                    problems.add(new ProjectProblem(
                            PEOPLE, "The repository '%s' is not configured".formatted(repository)));
                }
                continue;
            }
            projects.findByRepository(repository)
                    .filter(owner -> existing == null || !owner.key().equals(existing.key()))
                    .ifPresent(owner -> problems.add(new ProjectProblem(
                            PEOPLE,
                            "The repository '%s' belongs to the project '%s'".formatted(repository, owner.key()),
                            true)));
        }
    }

    private void coverage(WorkflowDefinition workflow, Set<String> repositories, List<ProjectProblem> problems) {
        if (!ProjectFloor.needsCoverage(workflow)) {
            return;
        }
        for (var repository : new TreeSet<>(repositories)) {
            if (!coverage.measures(repository)) {
                problems.add(new ProjectProblem(
                        PEOPLE,
                        "%s asks for the coverage of tests, and the repository '%s' has no settings to measure it"
                                .formatted(workflow.ref(), repository)));
            }
        }
    }

    private void endToEnd(WorkflowDefinition workflow, Set<String> repositories, List<ProjectProblem> problems) {
        if (!ProjectFloor.needsEndToEnd(workflow)) {
            return;
        }
        for (var repository : new TreeSet<>(repositories)) {
            if (!endToEnd.testsEndToEnd(repository)) {
                problems.add(new ProjectProblem(
                        PEOPLE,
                        "%s asks for end-to-end tests, and the repository '%s' has no settings to run them"
                                .formatted(workflow.ref(), repository)));
            }
        }
    }

    /** Who can approve for each role; whoever is named and cannot is a problem. */
    private Map<String, Set<String>> approving(
            Set<String> members, Map<String, ? extends Set<String>> approvers, List<ProjectProblem> problems) {
        var known = people.all().stream().collect(Collectors.toMap(Person::name, Person::approverRoles));
        for (var member : new TreeSet<>(members)) {
            if (!known.containsKey(member)) {
                problems.add(new ProjectProblem(PEOPLE, "The member '%s' is no user".formatted(member)));
            }
        }
        var approving = new HashMap<String, Set<String>>();
        new TreeMap<>(approvers).forEach((role, users) -> {
            for (var user : new TreeSet<>(users)) {
                if (!members.contains(user)) {
                    problems.add(new ProjectProblem(
                            PEOPLE, "'%s' approves as '%s' and must be a member".formatted(user, role)));
                } else if (known.containsKey(user) && !known.get(user).contains(role)) {
                    problems.add(new ProjectProblem(
                            PEOPLE,
                            "'%s' cannot approve as '%s': the user configuration does not give them this role"
                                    .formatted(user, role)));
                } else if (known.containsKey(user)) {
                    approving.computeIfAbsent(role, _ -> new LinkedHashSet<>()).add(user);
                }
            }
        });
        return approving;
    }

    private static void approvers(
            PolicyDemands policy,
            RiskClass riskClass,
            Optional<WorkflowDefinition> workflow,
            Map<String, RiskTier> added,
            Map<String, Set<String>> approving,
            List<ProjectProblem> problems,
            List<ProjectProblem> warnings) {
        var last = ProjectFloor.ofPolicy(policy, riskClass);
        ProjectFloor.lower(last, added);
        var required = new TreeMap<>(last);
        workflow.ifPresent(definition ->
                ProjectFloor.lower(required, ProjectFloor.approvals(policy, riskClass, definition)));
        required.forEach((role, tier) -> {
            if (approving.getOrDefault(role, Set.of()).isEmpty()) {
                problems.add(new ProjectProblem(
                        PEOPLE,
                        "Nobody approves as '%s', which is required from %s on: name a member who has this role"
                                .formatted(role, tier)));
            }
        });
        workflow.flatMap(definition -> tooFew(definition, last, approving)).ifPresent(warnings::add);
    }

    /** Each approval of a gate comes from another person, so one person for two roles leaves the gate closed. */
    private static Optional<ProjectProblem> tooFew(
            WorkflowDefinition workflow, Map<String, RiskTier> last, Map<String, Set<String>> approving) {
        for (int level = 0; level <= RiskTier.HIGHEST.level(); level++) {
            var tier = new RiskTier(level);
            for (var stage : workflow.stages()) {
                var roles = new TreeMap<String, RiskTier>();
                if (stage.gate() != null && !stage.gate().asksRequester()) {
                    ProjectFloor.lower(roles, stage.gate().approvers());
                }
                if (stage.equals(workflow.stages().getLast())) {
                    ProjectFloor.lower(roles, last);
                }
                // Those that nobody has are a problem of their own.
                var asked = roles.entrySet().stream()
                        .filter(entry -> tier.atLeast(entry.getValue()))
                        .map(Map.Entry::getKey)
                        .filter(role -> !approving.getOrDefault(role, Set.of()).isEmpty())
                        .toList();
                if (!eachHasTheirOwn(asked, approving)) {
                    return Optional.of(new ProjectProblem(
                            PEOPLE,
                            ("From %s on, a change needs approvals as %s from different people, and too few are named "
                                            + "for these roles: such a change cannot be approved")
                                    .formatted(tier, asked.stream()
                                            .map("'%s'"::formatted)
                                            .collect(Collectors.joining(" and ")))));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean eachHasTheirOwn(List<String> roles, Map<String, Set<String>> approving) {
        var roleOf = new HashMap<String, String>();
        return roles.stream().allMatch(role -> assign(role, approving, roleOf, new HashSet<>()));
    }

    /** Finds a person for the role, moving others to another role where that is possible. */
    private static boolean assign(
            String role, Map<String, Set<String>> approving, Map<String, String> roleOf, Set<String> tried) {
        for (var person : approving.get(role)) {
            if (tried.add(person)
                    && (!roleOf.containsKey(person) || assign(roleOf.get(person), approving, roleOf, tried))) {
                roleOf.put(person, role);
                return true;
            }
        }
        return false;
    }
}
