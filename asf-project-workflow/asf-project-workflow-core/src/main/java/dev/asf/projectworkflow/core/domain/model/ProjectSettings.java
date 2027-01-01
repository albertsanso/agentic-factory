package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Everything about a project that can change. {@code approvers} says who approves for which role, all of them
 * members, and {@code approvals} which further roles a change needs, each from its lowest tier on. Whether the
 * settings fit the policy, the workflow and the users is not known here.
 * {@code iterations} is null for continuous flow, and {@code automaticMerge} if people merge everything.
 */
public record ProjectSettings(
        String name,
        String riskClass,
        WorkflowRef workflow,
        SortedSet<String> repositories,
        SortedSet<String> members,
        SortedMap<String, SortedSet<String>> approvers,
        SortedMap<String, RiskTier> approvals,
        ProjectBudget budget,
        IterationSettings iterations,
        AutomaticMerge automaticMerge) {

    public static final int MAX_NAME = 100;

    /** As the workflow definitions write the roles of their gates. */
    private static final Pattern ROLE = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    public ProjectSettings(
            String name,
            String riskClass,
            WorkflowRef workflow,
            Set<String> repositories,
            Set<String> members,
            Map<String, ? extends Set<String>> approvers,
            Map<String, RiskTier> approvals,
            ProjectBudget budget,
            IterationSettings iterations) {
        this(name, riskClass, workflow, sorted(repositories), sorted(members), sortedSets(approvers),
                new TreeMap<>(approvals), budget, iterations, null);
    }

    /** Those of a project with continuous flow. */
    public ProjectSettings(
            String name,
            String riskClass,
            WorkflowRef workflow,
            Set<String> repositories,
            Set<String> members,
            Map<String, ? extends Set<String>> approvers,
            Map<String, RiskTier> approvals,
            ProjectBudget budget) {
        this(name, riskClass, workflow, repositories, members, approvers, approvals, budget, null);
    }

    public ProjectSettings {
        if (name == null || name.isBlank() || name.length() > MAX_NAME) {
            throw new IllegalArgumentException("A project needs a name of at most %d characters".formatted(MAX_NAME));
        }
        if (riskClass == null || !ROLE.matcher(riskClass).matches()) {
            throw new IllegalArgumentException("A project needs a risk class");
        }
        Objects.requireNonNull(workflow, "A project needs a workflow version");
        Objects.requireNonNull(budget, "budget must not be null");
        repositories = Collections.unmodifiableSortedSet(new TreeSet<>(repositories));
        members = Collections.unmodifiableSortedSet(new TreeSet<>(members));
        approvers = Collections.unmodifiableSortedMap(sortedSets(approvers));
        approvals = Collections.unmodifiableSortedMap(new TreeMap<>(approvals));
        approvers.forEach(ProjectSettings::requireRole);
        for (var entry : approvers.entrySet()) {
            for (var user : entry.getValue()) {
                if (!members.contains(user)) {
                    throw new IllegalArgumentException(
                            "'%s' approves as %s and must be a member".formatted(user, entry.getKey()));
                }
            }
        }
        approvals.forEach((role, tier) -> {
            requireRole(role, tier);
            if (tier.equals(RiskTier.LOWEST)) {
                throw new IllegalArgumentException(
                        "'%s' must be required from a tier from 1 to 3 on: tier 0 needs nobody".formatted(role));
            }
        });
    }

    public ProjectSettings withWorkflow(WorkflowRef version) {
        return new ProjectSettings(
                name, riskClass, version, repositories, members, approvers, approvals, budget, iterations,
                automaticMerge);
    }

    public ProjectSettings withAutomaticMerge(AutomaticMerge merging) {
        return new ProjectSettings(
                name, riskClass, workflow, repositories, members, approvers, approvals, budget, iterations, merging);
    }

    /** Those who approve for this role; none if the project names nobody. */
    public SortedSet<String> approversFor(String role) {
        return approvers.getOrDefault(role, Collections.emptySortedSet());
    }

    /** Whether this has the form of an approver role that people can have. */
    public static boolean isRole(String role) {
        return ROLE.matcher(role).matches() && !role.equals(Gate.REQUESTER);
    }

    private static void requireRole(String role, Object ignored) {
        if (!ROLE.matcher(role).matches()) {
            throw new IllegalArgumentException(
                    "'%s' is not an approver role in lower case, such as code-owner".formatted(role));
        }
        if (role.equals(Gate.REQUESTER)) {
            throw new IllegalArgumentException(
                    "'%s' cannot be assigned: it stands for the person who asked for the work".formatted(role));
        }
    }

    private static SortedSet<String> sorted(Set<String> values) {
        return new TreeSet<>(values);
    }

    private static SortedMap<String, SortedSet<String>> sortedSets(Map<String, ? extends Set<String>> values) {
        var sorted = new TreeMap<String, SortedSet<String>>();
        values.forEach((role, users) -> {
            // A role that names nobody says the same as one that is left out.
            if (!users.isEmpty()) {
                sorted.put(role, Collections.unmodifiableSortedSet(new TreeSet<>(users)));
            }
        });
        return sorted;
    }
}
