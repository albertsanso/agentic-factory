package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;

/** A person asked for a replay of a run. Its own ID stands for a work item. */
public record ReplayRequested(RunId runId, RunId replayOf, String actor) implements DomainEvent {}
