package dev.asf.knowledge.api;

/**
 * An artifact with its content: UTF-8 JSON, or the raw bytes of a type whose schema names a content media type, such
 * as the patch of a {@code change-set}.
 */
public record StoredArtifact(ArtifactRecord record, byte[] content) {}
