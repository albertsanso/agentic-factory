package dev.asf.platform.messaging;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Binds an event type to a handler. Delivery is at least once and unordered, so handlers must be
 * idempotent; the event ID is the natural idempotency key.
 */
public record Subscription<E extends DomainEvent>(Class<E> eventType, BiConsumer<UUID, E> handler) {}
