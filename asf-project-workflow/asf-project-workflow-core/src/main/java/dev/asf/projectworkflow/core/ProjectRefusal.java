package dev.asf.projectworkflow.core;

import java.util.List;

/** Why a project was not saved. {@code problems} are empty where the message says everything. */
public record ProjectRefusal(Reason reason, String message, List<ProjectProblem> problems) {

    public enum Reason {
        /** At least one problem is up to the person who entered it. */
        INVALID,
        /** The key or a repository belongs to another project. */
        TAKEN,
        /** Somebody changed the project after it was read. */
        OUTDATED,
        UNKNOWN,
        /** An iteration runs, and the change would switch the workflow or how the project iterates. */
        ITERATING,
        /** The change weakens the project, and the person has not the approver role {@code security}. */
        NEEDS_SECURITY,
        /** The repositories cannot be asked for at the moment. */
        UNAVAILABLE
    }

    public ProjectRefusal {
        problems = List.copyOf(problems);
    }

    public ProjectRefusal(Reason reason, String message) {
        this(reason, message, List.of());
    }

    /** Of findings that have problems. */
    public static ProjectRefusal of(ProjectFindings findings) {
        var problems = findings.problems();
        var taken = problems.stream().allMatch(ProjectProblem::taken);
        return new ProjectRefusal(
                taken ? Reason.TAKEN : Reason.INVALID,
                String.join("; ", problems.stream().map(ProjectProblem::message).toList()),
                problems);
    }

    public static ProjectRefusal unavailable() {
        return new ProjectRefusal(
                Reason.UNAVAILABLE, "The repositories cannot be checked at the moment. Try again later.");
    }
}
