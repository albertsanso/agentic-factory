package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import java.time.Instant;
import java.util.List;

/** An iteration started with the work of these requirements. */
public record IterationStarted(
        String project, int iteration, List<Integer> requirements, Instant endsAt, String actor)
        implements DomainEvent {}
