package dev.asf.operations.api;

import dev.asf.platform.kernel.DomainEvent;

/** A person approved a version of a runbook, which offers actions on production from then on. */
public record RunbookApproved(String runbook, String version, String repository, String digest, String person)
        implements DomainEvent {}
