package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;

/** Somebody changed the priority, owner or epic of a requirement. Null is none. */
public record RequirementArranged(
        String project,
        int number,
        Integer priorityFrom,
        Integer priorityTo,
        String ownerFrom,
        String ownerTo,
        Integer parentFrom,
        Integer parentTo,
        String actor) implements DomainEvent {}
