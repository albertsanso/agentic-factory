package dev.asf.toolgateway.core.domain.model;

/**
 * A file of the commit that a run starts from. {@code text} is its content read as UTF-8, of a very large file
 * possibly without its middle; {@code size} and {@code sha256} are of the whole content.
 */
public record SourceFile(String text, long size, String sha256) {}
