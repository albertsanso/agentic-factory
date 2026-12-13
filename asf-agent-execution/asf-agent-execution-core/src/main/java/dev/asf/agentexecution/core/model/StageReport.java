package dev.asf.agentexecution.core.model;

/** What a finished stage produced, for the stages after it. */
public record StageReport(String stage, String agentRole, String output) {}
