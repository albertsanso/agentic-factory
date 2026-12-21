package dev.asf.sample.rest;

import dev.asf.sample.core.domain.event.ProperEvent;

/** An adapter using a domain event. */
public record UsesEvent(ProperEvent used) {}
