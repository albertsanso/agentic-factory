package dev.asf.knowledge.core;

/** A type as its file declares it. {@code source} names the file, for messages. */
public record DeclaredArtifactType(String source, String type, String version, String schema) {}
