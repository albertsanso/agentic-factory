package dev.asf.platform.messaging;

import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Removes events that were delivered longer ago than the retention period. Others are never removed. Also says which
 * events wait for a release that knows them.
 */
public class OutboxCleanup {

    private static final Logger log = LoggerFactory.getLogger(OutboxCleanup.class);
    private static final int BATCH = 1000;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Duration retention;
    private final EventTypes types;

    public OutboxCleanup(JdbcClient jdbc, TransactionTemplate tx, Duration retention, EventTypes types) {
        if (!retention.isPositive()) {
            throw new IllegalArgumentException("The retention of events must be above zero: " + retention);
        }
        this.jdbc = jdbc;
        this.tx = tx;
        this.retention = retention;
        this.types = types;
    }

    /** In batches with a transaction each, so that no long transaction holds up the relay. */
    public void removeExpired() {
        long removed = 0;
        int batch;
        do {
            batch = tx.execute(_ -> jdbc.sql("""
                            delete from platform.outbox where id in (
                                select id from platform.outbox
                                where published_at < now() - ? * interval '1 millisecond'
                                limit ? for update skip locked)""")
                    .params(retention.toMillis(), BATCH)
                    .update());
            removed += batch;
        } while (batch > 0);
        if (removed > 0) {
            log.info("Removed {} delivered outbox events older than {}", removed, retention);
        }
    }

    /** Nothing delivers them here, and nothing else would tell an operator, for example after a return to an old release. */
    public void reportUnknown() {
        waitingUnknown()
                .forEach((type, count) -> log.warn(
                        "{} outbox events of the type {} wait: this release does not know it", count, type));
    }

    /** How many events of each type that this release does not know are neither delivered nor set aside. */
    Map<String, Long> waitingUnknown() {
        var waiting = new TreeMap<String, Long>();
        jdbc.sql("""
                        select type, count(*) as waiting from platform.outbox
                        where published_at is null and failed_at is null and type <> all(?)
                        group by type""")
                .param(types.deliverable())
                .query((RowCallbackHandler) row -> waiting.put(row.getString("type"), row.getLong("waiting")));
        return waiting;
    }
}
