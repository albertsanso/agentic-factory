package dev.asf.sample.core.domain.model;

import dev.asf.sample.core.application.proper.ProperCommand;

/** The domain using application. */
public record DomainUsesApplication(ProperCommand command) {}
