package dev.asf.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class OutboxMigrationTest {

    @Test
    void eventsFromBeforeRetriesArePendingAndDue() {
        var database = new OutboxDatabase().migrate("1");
        database.jdbc
                .sql("insert into platform.outbox (event_id, type, payload) values (?, 'Old', '{}')")
                .param(UUID.randomUUID())
                .update();

        Flyway.configure()
                .dataSource(database.dataSource)
                .schemas("platform")
                .defaultSchema("platform")
                .locations("classpath:db/migration/platform")
                .load()
                .migrate();

        assertThat(database.jdbc
                        .sql("""
                                select count(*) from platform.outbox
                                where published_at is null and failed_at is null and attempts = 0
                                    and next_attempt_at <= now()""")
                        .query(Long.class)
                        .single())
                .isOne();
    }
}
