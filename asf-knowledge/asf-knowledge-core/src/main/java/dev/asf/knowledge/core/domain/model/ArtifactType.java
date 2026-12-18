package dev.asf.knowledge.core.domain.model;

/** One published version of a type. It never changes; {@code contentHash} identifies its schema. */
public record ArtifactType(String type, String version, String schema, String contentHash) {}
