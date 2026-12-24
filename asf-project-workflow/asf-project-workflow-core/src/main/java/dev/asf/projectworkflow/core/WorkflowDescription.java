package dev.asf.projectworkflow.core;

/**
 * What the file of a definition says to people: its {@code title}, and what it is for. It is not part of what is
 * published, so it can be corrected without a new version.
 */
public record WorkflowDescription(String title, String use) {}
