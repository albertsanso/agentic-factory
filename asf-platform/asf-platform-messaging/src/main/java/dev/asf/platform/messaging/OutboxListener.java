package dev.asf.platform.messaging;

import dev.asf.platform.kernel.DomainEvent;

/**
 * Hears of each event when the transaction that appended it has committed, once, however often it is delivered
 * later. It is not a subscription: nothing is repeated, and it is not told after a restart.
 */
@FunctionalInterface
public interface OutboxListener {

    void appended(DomainEvent event);
}
