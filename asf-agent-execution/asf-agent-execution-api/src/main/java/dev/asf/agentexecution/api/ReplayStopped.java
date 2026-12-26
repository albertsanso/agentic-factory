package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;

/** A person stopped a replay, which ends it without any other event. Its own ID stands for a work item. */
public record ReplayStopped(RunId runId, RunId replayOf, String actor) implements DomainEvent {}
