package dev.asf.governance.api;

import dev.asf.platform.kernel.DomainEvent;

/** {@code actor} lifted the stop of automatic merging. */
public record AutomaticMergingResumed(String actor) implements DomainEvent {}
