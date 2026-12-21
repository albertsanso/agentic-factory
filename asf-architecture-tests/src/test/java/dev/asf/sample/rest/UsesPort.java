package dev.asf.sample.rest;

import dev.asf.sample.core.domain.port.ProperPort;

/** An adapter using a port. */
public record UsesPort(ProperPort used) {}
