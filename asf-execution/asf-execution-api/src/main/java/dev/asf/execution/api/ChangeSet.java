package dev.asf.execution.api;

/** All changes to a repository since {@code baseCommit}, as a binary-safe Git patch. */
public record ChangeSet(String baseCommit, String patch) {}
