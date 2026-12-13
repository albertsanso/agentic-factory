package dev.asf.execution.core;

/** All changes to a repository since {@code baseCommit}, as a binary-safe Git patch. */
public record Changes(String baseCommit, String patch) {}
