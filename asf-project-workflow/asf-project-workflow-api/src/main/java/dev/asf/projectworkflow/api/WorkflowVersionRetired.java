package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.DomainEvent;

/** {@code actor} retired a workflow version from the portal. */
public record WorkflowVersionRetired(String version, String actor) implements DomainEvent {}
