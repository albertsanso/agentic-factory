package dev.asf.sample.rest;

import dev.asf.sample.core.DomainService;

/** An adapter using a domain service. */
public record UsesDomainService(DomainService used) {}
