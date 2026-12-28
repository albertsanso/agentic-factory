package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Walk;
import dev.asf.projectworkflow.core.domain.model.WorkflowDifference;
import java.util.List;

/**
 * What publishing a draft would come to, computed and not stored. {@code ref} is the version that it would get,
 * {@code problem} why it is no valid version, and then there is no walk and no difference. {@code unfit} are the classes
 * of the active policy whose projects could not choose it.
 */
public record DraftCheck(
        WorkflowRef ref,
        WorkflowProblem problem,
        List<Demand> demands,
        List<Violation> violations,
        WorkflowDifference difference,
        List<ClassFit> unfit,
        List<ProjectFit> projects,
        List<Walk.Asked> asked,
        int mostRuns,
        RecentComparison recent) {

    /**
     * A check or approval that a chosen project or the policy demands. {@code item} is the check or role, or null for
     * the specification; {@code tier} is that from which a role is required, else null; {@code sources} say who demands it.
     */
    public record Demand(Walk.Kind kind, String item, RiskTier tier, List<String> sources) {

        public Demand {
            sources = List.copyOf(sources);
        }
    }

    /** A way on which something that is demanded is missing; {@code sources} are who demands it. */
    public record Violation(Walk.Violation way, String message, List<String> sources) {

        public Violation {
            sources = List.copyOf(sources);
        }
    }

    public record ClassFit(String name, List<String> reasons) {

        public ClassFit {
            reasons = List.copyOf(reasons);
        }
    }

    /**
     * A project that the draft names. {@code name} is null if there is none with this key. {@code waits} says that an
     * iteration holds it, so that it would get the version when that one is closed.
     */
    public record ProjectFit(
            String key, String name, String workflow, boolean waits, List<String> problems, List<String> warnings) {

        public ProjectFit {
            problems = List.copyOf(problems);
            warnings = List.copyOf(warnings);
        }
    }

    public DraftCheck {
        demands = List.copyOf(demands);
        violations = List.copyOf(violations);
        unfit = List.copyOf(unfit);
        projects = List.copyOf(projects);
        asked = List.copyOf(asked);
    }

    public boolean publishable() {
        return problem == null
                && violations.isEmpty()
                && projects.stream().allMatch(project -> project.problems().isEmpty());
    }

    /** Every reason why it cannot be published, in words. */
    public List<String> refusals() {
        var refusals = new java.util.ArrayList<String>();
        if (problem != null) {
            refusals.add(problem.message());
        }
        violations.forEach(violation -> refusals.add(violation.message()));
        projects.forEach(project -> project.problems()
                .forEach(found -> refusals.add("Project '%s': %s".formatted(project.key(), found))));
        return refusals;
    }
}
