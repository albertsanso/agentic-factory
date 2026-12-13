package dev.asf.platform.messaging;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Records events in the caller's transaction, so state and events commit together. */
public class Outbox {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public Outbox(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(DomainEvent event) {
        jdbc.sql("insert into platform.outbox (event_id, type, payload) values (?, ?, ?::jsonb)")
                .params(UUID.randomUUID(), event.getClass().getSimpleName(), json.writeValueAsString(event))
                .update();
    }
}
