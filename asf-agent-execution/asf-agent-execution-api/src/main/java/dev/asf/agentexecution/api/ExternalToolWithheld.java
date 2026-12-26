package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;

/** The definition of an approved tool changed, so it is withheld until it is approved. */
public record ExternalToolWithheld(String tool, String approvedDigest, String seenDigest) implements DomainEvent {}
