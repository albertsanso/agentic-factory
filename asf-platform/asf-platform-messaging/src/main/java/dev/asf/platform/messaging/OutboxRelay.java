package dev.asf.platform.messaging;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Delivers pending outbox events to the subscriptions of this process. */
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH = 100;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final List<Subscription<?>> subscriptions;

    public OutboxRelay(
            JdbcClient jdbc, TransactionTemplate tx, JsonMapper json, List<Subscription<?>> subscriptions) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.json = json;
        this.subscriptions = subscriptions;
    }

    /** One transaction per event: an event that fails stays pending and does not block the others. */
    public void deliverPending() {
        var ids = jdbc.sql("select id from platform.outbox where published_at is null order by id limit " + BATCH)
                .query(Long.class)
                .list();
        for (var id : ids) {
            try {
                tx.executeWithoutResult(_ -> deliver(id));
            } catch (RuntimeException e) {
                log.warn("Outbox event {} not delivered, will retry", id, e);
            }
        }
    }

    private void deliver(long id) {
        // Skips events that another process is delivering or has already delivered.
        jdbc.sql("""
                        select event_id, type, payload::text as payload from platform.outbox
                        where id = ? and published_at is null for update skip locked""")
                .param(id)
                .query(Pending.class)
                .optional()
                .ifPresent(event -> {
                    subscriptions.stream()
                            .filter(s -> s.eventType().getSimpleName().equals(event.type()))
                            .forEach(s -> dispatch(s, event));
                    jdbc.sql("update platform.outbox set published_at = now() where id = ?").param(id).update();
                });
    }

    private <E extends DomainEvent> void dispatch(Subscription<E> subscription, Pending event) {
        subscription.handler().accept(event.eventId(), json.readValue(event.payload(), subscription.eventType()));
    }

    private record Pending(UUID eventId, String type, String payload) {}
}
