package dev.asf.knowledge.core;

/** An artifact with its content, or with {@code content} null where the reader asked for none. */
public record StoredArtifact(ArtifactDetails artifact, byte[] content) {}
