package dev.asf.agentexecution.core.domain.model;

/** What a finished run produced, for the runs after it. {@code defectsFound} if it found the work wrong. */
public record StageReport(String stage, String agentRole, String output, boolean defectsFound) {}
