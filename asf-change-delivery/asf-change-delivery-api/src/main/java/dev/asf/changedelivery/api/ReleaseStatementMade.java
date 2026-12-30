package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;

/** A person made a statement about open points, which {@code covers} names. Its text stays out. */
public record ReleaseStatementMade(String project, int number, String version, String actor, List<String> covers)
        implements DomainEvent {}
