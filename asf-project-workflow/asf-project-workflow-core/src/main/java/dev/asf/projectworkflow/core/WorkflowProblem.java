package dev.asf.projectworkflow.core;

/** What is wrong with a definition. {@code stage} is null if it concerns none; the message names it where it does. */
public record WorkflowProblem(String stage, String message) {}
