package dev.asf.orchestrator.core.domain.model;

/** What a person answered when a work item was blocked for {@code reason}. */
public record Clarification(String reason, String answer) {}
