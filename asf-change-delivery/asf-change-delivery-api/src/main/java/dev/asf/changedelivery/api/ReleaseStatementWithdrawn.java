package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;

/** A person took a statement back. */
public record ReleaseStatementWithdrawn(String project, int number, String version, String actor, List<String> covers)
        implements DomainEvent {}
