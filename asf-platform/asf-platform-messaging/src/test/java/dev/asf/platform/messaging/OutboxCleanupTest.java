package dev.asf.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OutboxCleanupTest {

    private final OutboxDatabase database = new OutboxDatabase();
    private final OutboxCleanup cleanup = new OutboxCleanup(
            database.jdbc, database.tx, Duration.ofDays(30), new EventTypes(Set.of("Pending"), Set.of("Retired")));

    @BeforeEach
    void emptyOutbox() {
        database.migrate("latest");
    }

    @Test
    void removesWhatWasDeliveredBeforeTheRetentionPeriodInAsManyBatchesAsItTakes() {
        insert(2500, "Expired", "40 days", "now() - interval '31 days'", "null");
        insert(1, "DeliveredRecently", "40 days", "now() - interval '29 days'", "null");
        insert(1, "Pending", "40 days", "null", "null");
        insert(1, "SetAside", "40 days", "null", "now() - interval '35 days'");

        cleanup.removeExpired();

        assertThat(database.jdbc
                        .sql("select type from platform.outbox order by id")
                        .query(String.class)
                        .list())
                .containsExactly("DeliveredRecently", "Pending", "SetAside");
    }

    @Test
    void refusesARetentionThatIsNotAboveZero() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new OutboxCleanup(
                        database.jdbc, database.tx, Duration.ZERO, new EventTypes(Set.of(), Set.of())));
    }

    @Test
    void countsWhatWaitsForAnotherReleaseByType() {
        insert(3, "Newer", "1 day", "null", "null");
        insert(1, "AlsoNewer", "1 day", "null", "null");
        insert(1, "Newer", "1 day", "now()", "null");
        insert(1, "Newer", "1 day", "null", "now()");
        insert(1, "Pending", "1 day", "null", "null");
        insert(1, "Retired", "1 day", "null", "null");

        assertThat(cleanup.waitingUnknown()).isEqualTo(Map.of("Newer", 3L, "AlsoNewer", 1L));
        cleanup.reportUnknown();
    }

    private void insert(int count, String type, String age, String publishedAt, String failedAt) {
        database.jdbc
                .sql("insert into platform.outbox (event_id, type, payload, occurred_at, published_at, failed_at) "
                        + "select gen_random_uuid(), ?, '{}', now() - ?::interval, " + publishedAt + ", " + failedAt
                        + " from generate_series(1, ?)")
                .params(type, age, count)
                .update();
    }
}
