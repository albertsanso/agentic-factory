package dev.asf.projectworkflow.core;

/**
 * Something that keeps a project from being saved, or that a project lacks, with the step of the setup where it
 * belongs. {@code taken} says that another project has what this one asks for.
 */
public record ProjectProblem(SetupStep step, String message, boolean taken) {

    public ProjectProblem(SetupStep step, String message) {
        this(step, message, false);
    }
}
