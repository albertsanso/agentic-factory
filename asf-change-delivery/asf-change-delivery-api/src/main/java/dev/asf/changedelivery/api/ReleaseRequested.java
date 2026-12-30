package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;

/** A release was prepared, or is to be read again: its commits are read outside any workflow. */
public record ReleaseRequested(String project, int number) implements DomainEvent {}
