package dev.asf.platform.messaging;

import dev.asf.platform.kernel.DomainEvent;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Delivers due outbox events to the subscriptions of this process. Events of a type that this release does not know
 * are left alone, for a process of the release that recorded them.
 */
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH = 100;
    private static final int MAX_ERROR_LENGTH = 2000;
    private static final String DUE =
            "published_at is null and failed_at is null and next_attempt_at <= now() and type = any(?)";

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final List<Subscription<?>> subscriptions;
    private final RetryPolicy retry;
    private final String[] deliverable;

    public OutboxRelay(
            JdbcClient jdbc,
            TransactionTemplate tx,
            JsonMapper json,
            List<Subscription<?>> subscriptions,
            RetryPolicy retry,
            EventTypes types) {
        for (var subscription : subscriptions) {
            var type = subscription.eventType().getSimpleName();
            if (!types.known().contains(type)) {
                throw new IllegalStateException(
                        "There is a subscription to " + type + ", which is not among the known event types");
            }
        }
        this.jdbc = jdbc;
        this.tx = tx;
        this.json = json;
        this.subscriptions = subscriptions;
        this.retry = retry;
        this.deliverable = types.deliverable();
    }

    /**
     * One transaction per event: an event that fails does not block the others. It is retried later, or set
     * aside after the last allowed attempt.
     */
    public void deliverPending() {
        var ids = jdbc.sql("select id from platform.outbox where " + DUE + " order by next_attempt_at, id limit "
                        + BATCH)
                .param(deliverable)
                .query(Long.class)
                .list();
        for (var id : ids) {
            var read = new AtomicReference<Pending>();
            try {
                tx.executeWithoutResult(_ -> deliver(id, read));
            } catch (Throwable failure) {
                // Also errors: whatever one event does, the batch goes on.
                recordFailure(id, read.get(), failure);
            }
        }
    }

    private void deliver(long id, AtomicReference<Pending> read) {
        // Skips events that another process is delivering, or has delivered, delayed or set aside.
        jdbc.sql("select event_id, type, payload::text as payload, attempts from platform.outbox where id = ? and "
                        + DUE + " for update skip locked")
                .params(id, deliverable)
                .query(Pending.class)
                .optional()
                .ifPresent(event -> {
                    read.set(event);
                    subscriptions.stream()
                            .filter(s -> s.eventType().getSimpleName().equals(event.type()))
                            .forEach(s -> dispatch(s, event));
                    jdbc.sql("update platform.outbox set published_at = now() where id = ?").param(id).update();
                });
    }

    private <E extends DomainEvent> void dispatch(Subscription<E> subscription, Pending event) {
        subscription.handler().accept(event.eventId(), json.readValue(event.payload(), subscription.eventType()));
    }

    /** In a transaction of its own, as that of the delivery is rolled back. */
    private void recordFailure(long id, Pending event, Throwable failure) {
        if (event == null) {
            // It was not even read, so this says nothing about the event.
            log.warn("Outbox event {} not read, will retry", id, failure);
            return;
        }
        var attempts = event.attempts() + 1;
        var setAside = attempts >= retry.maxAttempts();
        var delay = setAside ? 0 : retry.delayAfter(attempts).toMillis();
        try {
            // Changes nothing if another process has counted this attempt or delivered the event.
            int recorded = tx.execute(_ -> jdbc.sql("""
                            update platform.outbox
                            set attempts = ?, last_error = ?, failed_at = case when ? then now() end,
                                next_attempt_at = now() + ? * interval '1 millisecond'
                            where id = ? and published_at is null and failed_at is null and attempts = ?""")
                    .params(attempts, describe(failure), setAside, delay, id, event.attempts())
                    .update());
            if (recorded == 1 && setAside) {
                log.error("Outbox event {} set aside after {} attempts", event.eventId(), attempts, failure);
            } else {
                log.warn("Outbox event {} not delivered, attempt {}", event.eventId(), attempts, failure);
            }
        } catch (RuntimeException e) {
            // Without the database no attempt is used up, so an outage sets no events aside.
            e.addSuppressed(failure);
            log.warn("Failure of outbox event {} not recorded, will retry", event.eventId(), e);
        }
    }

    private static String describe(Throwable failure) {
        var text = new StringBuilder();
        var seen = new HashSet<Throwable>();
        for (var cause = failure; cause != null && seen.add(cause); cause = cause.getCause()) {
            text.append(text.isEmpty() ? "" : "; caused by ").append(cause.getClass().getName());
            if (cause.getMessage() != null) {
                text.append(": ").append(cause.getMessage());
            }
        }
        // PostgreSQL does not store the null character.
        var description = text.toString().replace("\0", "");
        return description.substring(0, Math.min(description.length(), MAX_ERROR_LENGTH));
    }

    private record Pending(UUID eventId, String type, String payload, int attempts) {}
}
