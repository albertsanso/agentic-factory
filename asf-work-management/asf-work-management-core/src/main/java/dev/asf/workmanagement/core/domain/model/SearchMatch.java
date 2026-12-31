package dev.asf.workmanagement.core.domain.model;

/** A file that a search found; {@code name} and {@code version} are empty if there is none or it cannot be told. */
public record SearchMatch(String path, String name, String version) {}
