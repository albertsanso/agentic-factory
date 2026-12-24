package dev.asf.projectworkflow.core.domain.model;

/** One setting of a project that changed. {@code from} is null for a new project, and either if it is not set. */
public record ProjectChange(String setting, String from, String to) {}
