package dev.asf.projectworkflow.core;

import dev.asf.governance.api.ActivePolicy;
import dev.asf.governance.api.PolicyDemands;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.projectworkflow.core.domain.model.Demands;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.Walk;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublicationRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowWalks;
import dev.asf.workmanagement.api.IterationApi;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Every check that a draft passes before it is published. Publishing asks it again and keeps no earlier result: the
 * checks take a moment, and a policy can have been activated in between.
 */
public class DraftChecks {

    private final WorkflowDefinitionRepository published;
    private final WorkflowPublicationRepository publications;
    private final WorkflowDefinitionCheck check;
    private final AgentRoles roles;
    private final WorkflowWalks walks;
    private final ActivePolicy policy;
    private final ProjectRepository projects;
    private final ProjectChecks projectChecks;
    private final IterationApi iterations;
    private final RecentSample recent;

    public DraftChecks(
            WorkflowDefinitionRepository published,
            WorkflowPublicationRepository publications,
            WorkflowDefinitionCheck check,
            AgentRoles roles,
            WorkflowWalks walks,
            ActivePolicy policy,
            ProjectRepository projects,
            ProjectChecks projectChecks,
            IterationApi iterations,
            RecentSample recent) {
        this.published = published;
        this.publications = publications;
        this.check = check;
        this.roles = roles;
        this.walks = walks;
        this.policy = policy;
        this.projects = projects;
        this.projectChecks = projectChecks;
        this.iterations = iterations;
        this.recent = recent;
    }

    /** @throws dev.asf.execution.api.SandboxException if the repositories cannot be asked for */
    public DraftCheck check(WorkflowDraft draft) {
        var built = DraftDefinition.of(draft, published);
        var demands = policy.demands();
        var chosen = draft.projects().stream().map(key -> Map.entry(key, find(key))).toList();

        var demanded = new LinkedHashMap<String, DraftCheck.Demand>();
        var policySource = "the active policy %s".formatted(demands.version());
        demand(demanded, ProjectFloor.demands(demands, null), policySource);
        var walked = new LinkedHashMap<String, Demands>();
        walked.put(policySource, ProjectFloor.demands(demands, null));
        chosen.forEach(entry -> entry.getValue().ifPresent(project -> demands.riskClass(project.settings().riskClass())
                .ifPresent(riskClass -> {
                    var source = "the risk class '%s' of the project '%s'".formatted(riskClass.name(), project.key());
                    var asked = ProjectFloor.demands(demands, riskClass);
                    demand(demanded, asked, source);
                    walked.put(source, asked);
                })));

        var problem = built.problem() != null
                ? built.problem()
                : check.problem(built.definition()).orElseGet(() -> unchanged(built.definition()));
        var fits = chosen.stream()
                .map(entry -> fit(entry.getKey(), entry.getValue(), problem == null ? built.definition() : null))
                .toList();
        if (built.definition() == null || check.problem(built.definition()).isPresent()) {
            return new DraftCheck(
                    built.ref(), problem, List.copyOf(demanded.values()), List.of(),
                    new WorkflowDifference(List.of(), List.of()), List.of(), fits, List.of(), 0, null);
        }
        var definition = built.definition();
        var violations = new LinkedHashMap<String, DraftCheck.Violation>();
        var asked = new LinkedHashSet<Walk.Asked>();
        var mostRuns = 0;
        for (var entry : walked.entrySet()) {
            var walk = walks.walk(definition, entry.getValue());
            walk.violations().forEach(found -> violations.merge(
                    found.kind() + "/" + found.missing(),
                    new DraftCheck.Violation(found, words(found, List.of(entry.getKey())), List.of(entry.getKey())),
                    (one, other) -> {
                        var sources = new ArrayList<>(one.sources());
                        sources.addAll(other.sources());
                        return new DraftCheck.Violation(one.way(), words(one.way(), sources), sources);
                    }));
            asked.addAll(walk.asked());
            mostRuns = Math.max(mostRuns, walk.mostRuns());
        }
        var base = published.find(draft.base()).orElseThrow();
        return new DraftCheck(
                built.ref(),
                problem,
                List.copyOf(demanded.values()),
                List.copyOf(violations.values()),
                ControlDifference.of(base, definition, roles.keeping()),
                unfit(demands, definition),
                fits,
                merged(asked),
                mostRuns,
                RecentComparison.of(base, definition, recent.of(draft.base().name())));
    }

    /** The demands of a class add roles to what the policy alone asks at a tier and stage, so these come together. */
    private static List<Walk.Asked> merged(Set<Walk.Asked> asked) {
        var merged = new LinkedHashMap<String, Walk.Asked>();
        asked.forEach(one -> merged.merge(one.tier().level() + "/" + one.stage(), one, (known, other) -> {
            var added = new java.util.TreeSet<>(known.byDemands());
            added.addAll(other.byDemands());
            return new Walk.Asked(known.tier(), known.stage(), known.byDefinition(), List.copyOf(added));
        }));
        return merged.values().stream()
                .sorted(java.util.Comparator.comparingInt((Walk.Asked one) -> one.tier().level()))
                .toList();
    }

    private Optional<Project> find(String key) {
        try {
            return projects.find(new ProjectKey(key));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static void demand(Map<String, DraftCheck.Demand> demanded, Demands demands, String source) {
        demands.approvals().forEach((role, tier) -> add(demanded, Walk.Kind.APPROVAL, role, tier, source));
        demands.checks().stream()
                .sorted()
                .map(QualityCheck::label)
                .forEach(label -> add(demanded, Walk.Kind.CHECK, label, null, source));
        if (demands.specification()) {
            add(demanded, Walk.Kind.SPECIFICATION, null, null, source);
        }
    }

    private static void add(
            Map<String, DraftCheck.Demand> demanded,
            Walk.Kind kind,
            String item,
            dev.asf.platform.kernel.RiskTier tier,
            String source) {
        demanded.merge(
                kind + "/" + item,
                new DraftCheck.Demand(kind, item, tier, List.of(source)),
                (one, other) -> {
                    var sources = new ArrayList<>(one.sources());
                    if (!sources.contains(source)) {
                        sources.add(source);
                    }
                    var lowest = one.tier() == null || one.tier().atLeast(Objects.requireNonNullElse(tier, one.tier()))
                            ? Objects.requireNonNullElse(tier, one.tier())
                            : one.tier();
                    return new DraftCheck.Demand(kind, item, lowest, sources);
                });
    }

    /** A version that says the same as one that exists and can be chosen is no new version. */
    private WorkflowProblem unchanged(WorkflowDefinition draft) {
        var retired = publications.all().stream()
                .filter(publication -> publication.retired())
                .map(publication -> publication.ref())
                .collect(java.util.stream.Collectors.toSet());
        return published.versions(draft.ref().name()).stream()
                .sorted()
                .map(version -> new dev.asf.platform.kernel.WorkflowRef(draft.ref().name(), version))
                .filter(ref -> !retired.contains(ref))
                .filter(ref -> published.find(ref)
                        .filter(other -> new WorkflowDefinition(
                                        draft.ref(), other.stages(), other.result(), other.feedbackTo(),
                                        other.iterations(),
                                        other.release())
                                .equals(draft))
                        .isPresent())
                .findFirst()
                .map(ref -> new WorkflowProblem(null, "Nothing has changed: the draft equals %s".formatted(ref)))
                .orElse(null);
    }

    private static String words(Walk.Violation found, List<String> sources) {
        var way = String.join(" → ", found.way());
        var demanded = String.join(" and ", sources);
        var changed = found.changedBy() == null ? "" : ", as stage '%s' can change the code".formatted(found.changedBy());
        return switch (found.kind()) {
            case CHECK -> "On the way %s, a change is delivered without the check '%s', which %s demands%s"
                    .formatted(way, found.missing(), demanded, changed);
            case APPROVAL -> "On the way %s, a change is delivered without an approval as '%s', which %s demands%s"
                    .formatted(way, found.missing(), demanded, changed);
            case SPECIFICATION -> "On the way %s, a change is delivered without an approved specification, which %s demands"
                    .formatted(way, demanded);
            case NO_DELIVERY -> "After the way %s, nothing leads to a delivery".formatted(way);
        };
    }

    private static List<DraftCheck.ClassFit> unfit(PolicyDemands policy, WorkflowDefinition definition) {
        return policy.classes().stream()
                .map(riskClass -> new DraftCheck.ClassFit(
                        riskClass.name(), ProjectFloor.lacking(riskClass, definition)))
                .filter(fit -> !fit.reasons().isEmpty())
                .toList();
    }

    private DraftCheck.ProjectFit fit(String key, Optional<Project> project, WorkflowDefinition definition) {
        if (project.isEmpty()) {
            return new DraftCheck.ProjectFit(
                    key, null, null, false, List.of("There is no project '%s'".formatted(key)), List.of());
        }
        var settings = project.get().settings();
        var findings = definition == null ? null : projectChecks.checkFollowing(project.get(), definition);
        return new DraftCheck.ProjectFit(
                key,
                settings.name(),
                settings.workflow().toString(),
                iterations.running(key).isPresent(),
                findings == null ? List.of() : findings.problems().stream().map(ProjectProblem::message).toList(),
                findings == null ? List.of() : findings.warnings().stream().map(ProjectProblem::message).toList());
    }
}
