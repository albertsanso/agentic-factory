package dev.asf.sample.rest;

import dev.asf.sample.core.domain.model.ProperAggregate;

/** An adapter using an aggregate. */
public record UsesAggregate(ProperAggregate used) {}
