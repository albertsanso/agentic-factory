package dev.asf.knowledge.api;

/** One published version of a type of artifact. {@code schema} is a JSON Schema and never changes. */
public record ArtifactType(String type, String version, String schema) {}
