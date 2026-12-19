package dev.asf.platform.messaging;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/**
 * Takes note of each event inside the transaction that appends it, after the insert. Unlike an
 * {@link OutboxListener} it is not told after the commit and its failure is not logged: when it throws, the
 * append fails, and the state change that it belongs to is rolled back with it.
 */
@FunctionalInterface
public interface OutboxRecorder {

    void record(UUID eventId, DomainEvent event);
}
