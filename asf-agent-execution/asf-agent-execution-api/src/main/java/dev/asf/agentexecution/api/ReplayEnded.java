package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;

/** A replay ended by itself, in place of the events that start workflows. Its own ID stands for a work item. */
public record ReplayEnded(RunId runId, RunId replayOf, String outcome, int attempts) implements DomainEvent {}
