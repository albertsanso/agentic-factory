package dev.asf.platform.observability;

/** What a span of a run names besides the run and the attempt. */
public record RunIdentity(String workItemId, String stage, String agentRole) {}
