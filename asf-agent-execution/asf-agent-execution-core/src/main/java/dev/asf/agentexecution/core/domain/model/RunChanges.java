package dev.asf.agentexecution.core.domain.model;

/** All changes a work item has made to its repository so far, as a Git patch against {@code baseCommit}. */
public record RunChanges(String baseCommit, String patch) {}
