package dev.asf.governance.api;

import dev.asf.platform.kernel.DomainEvent;

/** {@code actor} stopped all automatic merging. */
public record AutomaticMergingStopped(String actor) implements DomainEvent {}
