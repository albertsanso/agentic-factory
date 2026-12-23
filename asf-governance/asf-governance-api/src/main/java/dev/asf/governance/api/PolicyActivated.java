package dev.asf.governance.api;

import dev.asf.platform.kernel.DomainEvent;

/**
 * The policy version {@code version} is the active one from now on. {@code previous} is null for the first activation,
 * which the system makes; every other one is by the person {@code actor}.
 */
public record PolicyActivated(String version, String previous, String actor) implements DomainEvent {}
