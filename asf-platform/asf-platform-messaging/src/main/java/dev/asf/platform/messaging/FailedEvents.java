package dev.asf.platform.messaging;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The events that the relay has set aside, for an operator to see and replay. */
public class FailedEvents {

    private static final int LIMIT = 100;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public FailedEvents(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Up to 100 of them, the longest set aside first. */
    public List<FailedEvent> list() {
        return jdbc.sql("""
                        select event_id, type, payload::text as payload, occurred_at, failed_at, attempts, last_error
                        from platform.outbox where failed_at is not null order by failed_at, id limit """
                        + " " + LIMIT)
                .query((row, _) -> event(row))
                .list();
    }

    /** Makes the event due again, with all its attempts. The relay then delivers it like any other. */
    public Replay replay(UUID eventId) {
        var replayed = jdbc.sql("""
                        update platform.outbox set attempts = 0, failed_at = null, next_attempt_at = now()
                        where event_id = ? and failed_at is not null""")
                .param(eventId)
                .update();
        if (replayed == 1) {
            return Replay.REPLAYED;
        }
        var known = jdbc.sql("select count(*) from platform.outbox where event_id = ?")
                .param(eventId)
                .query(Long.class)
                .single();
        return known == 0 ? Replay.UNKNOWN : Replay.NOT_SET_ASIDE;
    }

    private FailedEvent event(ResultSet row) throws SQLException {
        return new FailedEvent(
                row.getObject("event_id", UUID.class),
                row.getString("type"),
                json.readTree(row.getString("payload")),
                row.getObject("occurred_at", OffsetDateTime.class).toInstant(),
                row.getObject("failed_at", OffsetDateTime.class).toInstant(),
                row.getInt("attempts"),
                row.getString("last_error"));
    }

    public record FailedEvent(
            UUID eventId,
            String type,
            JsonNode payload,
            Instant occurredAt,
            Instant failedAt,
            int attempts,
            String error) {}

    public enum Replay {
        REPLAYED,
        UNKNOWN,
        NOT_SET_ASIDE
    }
}
