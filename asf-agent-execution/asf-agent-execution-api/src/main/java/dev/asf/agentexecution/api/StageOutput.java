package dev.asf.agentexecution.api;

/** The report of an earlier run; {@code defectsFound} if it found the work wrong. */
public record StageOutput(String stage, String agentRole, String output, boolean defectsFound) {}
