package dev.asf.sample.rest;

import dev.asf.sample.core.application.proper.ProperCommandHandler;

/** An adapter using a handler. */
public record UsesHandler(ProperCommandHandler used) {}
