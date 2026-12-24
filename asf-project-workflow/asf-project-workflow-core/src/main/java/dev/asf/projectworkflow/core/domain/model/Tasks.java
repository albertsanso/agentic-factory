package dev.asf.projectworkflow.core.domain.model;

/** The stage runs the tasks of the plan from the stage before it, at most {@code maxParallel} at the same time. */
public record Tasks(int maxParallel) {

    public static final int MOST = 8;
}
