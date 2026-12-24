package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;

/** An iteration was closed. The lists have the unfinished requirements by what was decided about them. */
public record IterationClosed(
        String project, int iteration, List<Integer> carriedOver, List<Integer> returned, String actor)
        implements DomainEvent {}
