package dev.asf.agentexecution.api;

/** All changes a work item has made to its repository so far, as a Git patch against {@code baseCommit}. */
public record CodeChange(String baseCommit, String patch) {}
