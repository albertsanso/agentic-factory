package dev.asf.projectworkflow.core;

/** The check of a draft, or why there is none: exactly one of the two is null. */
public record DraftCheckResult(DraftCheck check, WorkflowRefusal refusal) {}
