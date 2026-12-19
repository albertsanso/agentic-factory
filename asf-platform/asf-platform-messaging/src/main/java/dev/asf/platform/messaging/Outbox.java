package dev.asf.platform.messaging;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/** Records events in the caller's transaction, so state and events commit together. */
public class Outbox {

    private static final Logger log = LoggerFactory.getLogger(Outbox.class);

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Supplier<List<OutboxListener>> listeners;
    private final Supplier<List<OutboxRecorder>> recorders;

    public Outbox(JdbcClient jdbc, JsonMapper json) {
        this(jdbc, json, List::of);
    }

    /** {@code listeners} is asked at each commit, so that a listener may itself depend on this outbox. */
    public Outbox(JdbcClient jdbc, JsonMapper json, Supplier<List<OutboxListener>> listeners) {
        this(jdbc, json, listeners, List::of);
    }

    /** {@code recorders} is asked at each append, for the same reason. */
    public Outbox(
            JdbcClient jdbc,
            JsonMapper json,
            Supplier<List<OutboxListener>> listeners,
            Supplier<List<OutboxRecorder>> recorders) {
        this.jdbc = jdbc;
        this.json = json;
        this.listeners = listeners;
        this.recorders = recorders;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(DomainEvent event) {
        var eventId = UUID.randomUUID();
        jdbc.sql("insert into platform.outbox (event_id, type, payload) values (?, ?, ?::jsonb)")
                .params(eventId, event.getClass().getSimpleName(), json.writeValueAsString(event))
                .update();
        // A recorder that throws fails the append, and with it the transaction: no state and no event remain.
        recorders.get().forEach(recorder -> recorder.record(eventId, event));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                listeners.get().forEach(listener -> tell(listener, event));
            }
        });
    }

    /** What happened is committed: a listener that fails must not make the caller think it was not. */
    private static void tell(OutboxListener listener, DomainEvent event) {
        try {
            listener.appended(event);
        } catch (RuntimeException e) {
            log.warn("A listener failed on {}", event.getClass().getSimpleName(), e);
        }
    }
}
