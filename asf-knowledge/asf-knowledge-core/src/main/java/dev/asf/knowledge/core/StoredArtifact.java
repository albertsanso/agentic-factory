package dev.asf.knowledge.core;

import dev.asf.knowledge.core.domain.model.Artifact;

/** An artifact with its content, or with {@code content} null where the reader asked for none. */
public record StoredArtifact(Artifact artifact, byte[] content) {}
