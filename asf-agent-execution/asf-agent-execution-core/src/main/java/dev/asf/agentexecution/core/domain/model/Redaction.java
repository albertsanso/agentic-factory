package dev.asf.agentexecution.core.domain.model;

/**
 * Something that was replaced by a placeholder before a model call left the factory. {@code place} is the ID of
 * the tool call whose result held it, or {@code prompt}. Never holds the value.
 */
public record Redaction(String place, String kind) {}
