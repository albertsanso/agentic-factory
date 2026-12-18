package dev.asf.knowledge.api;

/** An artifact with its content, which is UTF-8 JSON. */
public record StoredArtifact(ArtifactRecord record, byte[] content) {}
