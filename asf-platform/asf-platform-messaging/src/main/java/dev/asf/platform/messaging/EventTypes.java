package dev.asf.platform.messaging;

import dev.asf.platform.kernel.DomainEvent;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The event types of a release, by simple class name. {@code known} are those that it can record, with or without a
 * subscription; {@code retired} those that an earlier release recorded and this one has removed or renamed. An
 * event of any other type belongs to a newer release, and waits for a process that knows it.
 */
public record EventTypes(Set<String> known, Set<String> retired) {

    public EventTypes {
        known = Set.copyOf(known);
        retired = Set.copyOf(retired);
        for (var type : retired) {
            if (known.contains(type)) {
                throw new IllegalArgumentException("The event type " + type + " is retired and still in use");
            }
        }
    }

    public static EventTypes of(Collection<Class<? extends DomainEvent>> known, Set<String> retired) {
        return new EventTypes(known.stream().map(Class::getSimpleName).collect(Collectors.toSet()), retired);
    }

    /** Those that a relay of this release may mark as delivered. */
    String[] deliverable() {
        return Stream.concat(known.stream(), retired.stream()).toArray(String[]::new);
    }
}
