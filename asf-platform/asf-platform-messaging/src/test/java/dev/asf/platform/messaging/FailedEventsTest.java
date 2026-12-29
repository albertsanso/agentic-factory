package dev.asf.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.platform.kernel.DomainEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class FailedEventsTest {

    record Happened(String what) implements DomainEvent {}

    private final OutboxDatabase database = new OutboxDatabase();
    private final JsonMapper json = JsonMapper.builder().build();
    private final List<EventReplayed> noted = new ArrayList<>();
    private final Outbox outbox = new Outbox(database.jdbc, json, List::of, () -> List.of((_, event) -> {
        if (event instanceof EventReplayed replayed) {
            noted.add(replayed);
        }
    }));
    private final FailedEvents events = new FailedEvents(database.jdbc, json, outbox, database.tx);
    private final List<UUID> delivered = new ArrayList<>();
    private boolean broken;

    private final OutboxRelay relay = new OutboxRelay(
            database.jdbc,
            database.tx,
            json,
            List.of(new Subscription<>(Happened.class, (id, _) -> {
                if (broken) {
                    throw new IllegalStateException("broken");
                }
                delivered.add(id);
            })),
            new RetryPolicy(2, Duration.ofMillis(1), Duration.ofMillis(1)),
            EventTypes.of(List.of(Happened.class), Set.of()));

    @BeforeEach
    void emptyOutbox() {
        database.migrate("latest");
    }

    @Test
    void listsOnlyEventsThatWereSetAsideOldestFailureFirst() {
        var later = insert("now()");
        var first = insert("now() - interval '1 hour'");
        insert("null");

        assertThat(events.list()).extracting(FailedEvents.FailedEvent::eventId).containsExactly(first, later);
        var event = events.list().getFirst();
        assertThat(event.type()).isEqualTo("Happened");
        assertThat(event.payload().get("what").asString()).isEqualTo("it");
        assertThat(event.attempts()).isEqualTo(2);
        assertThat(event.error()).isEqualTo("broken");
        assertThat(event.occurredAt()).isNotNull();
        assertThat(event.failedAt()).isNotNull();
    }

    @Test
    void listsAtMostAHundred() {
        for (var i = 0; i < 101; i++) {
            insert("now()");
        }

        assertThat(events.list()).hasSize(100);
    }

    @Test
    void aReplayedEventIsDeliveredWithTheSameId() {
        var id = insert("now()");

        assertThat(events.replay(id, "ops")).isEqualTo(FailedEvents.Replay.REPLAYED);
        relay.deliverPending();

        assertThat(delivered).containsExactly(id);
        assertThat(events.list()).isEmpty();
    }

    @Test
    void aReplayedEventThatFailsAgainIsSetAsideAfterAllItsAttempts() throws Exception {
        var id = insert("now()");
        broken = true;
        events.replay(id, "ops");

        relay.deliverPending();
        assertThat(events.list()).isEmpty();

        Thread.sleep(20);
        relay.deliverPending();
        assertThat(events.list()).singleElement().satisfies(event -> {
            assertThat(event.attempts()).isEqualTo(2);
            assertThat(event.error()).isEqualTo("java.lang.IllegalStateException: broken");
        });
    }

    @Test
    void refusesToReplayAnEventThatIsNotSetAside() {
        var pending = insert("null");
        var done = insert("null");
        database.jdbc
                .sql("update platform.outbox set published_at = now() where event_id = ?")
                .param(done)
                .update();
        var before = rows();

        assertThat(events.replay(pending, "ops")).isEqualTo(FailedEvents.Replay.NOT_SET_ASIDE);
        assertThat(events.replay(done, "ops")).isEqualTo(FailedEvents.Replay.NOT_SET_ASIDE);
        assertThat(events.replay(UUID.randomUUID(), "ops")).isEqualTo(FailedEvents.Replay.UNKNOWN);
        assertThat(rows()).isEqualTo(before);
    }

    @Test
    void aReplayNamesTheOperatorTheEventAndItsWorkItem() {
        var id = UUID.randomUUID();
        var workItem = UUID.randomUUID();
        database.jdbc
                .sql("insert into platform.outbox (event_id, type, payload, attempts, failed_at) "
                        + "values (?, 'Happened', ?::jsonb, 2, now())")
                .params(id, "{\"workItemId\": {\"value\": \"" + workItem + "\"}}")
                .update();

        events.replay(id, "ops");

        assertThat(noted).singleElement().satisfies(replayed -> {
            assertThat(replayed.replayedEventId()).isEqualTo(id);
            assertThat(replayed.replayedType()).isEqualTo("Happened");
            assertThat(replayed.actor()).isEqualTo("ops");
            assertThat(replayed.workItemId().value()).isEqualTo(workItem);
        });
        assertThat(database.jdbc
                        .sql("select count(*) from platform.outbox where type = 'EventReplayed'")
                        .query(Long.class)
                        .single())
                .isOne();
    }

    @Test
    void aReplayThatIsRefusedLeavesNoRecord() {
        var pending = insert("null");

        events.replay(pending, "ops");
        events.replay(UUID.randomUUID(), "ops");

        assertThat(noted).isEmpty();
    }

    @Test
    void aReplayWhoseRecordFailsLeavesTheEventSetAside() {
        var failing = new FailedEvents(
                database.jdbc,
                json,
                new Outbox(database.jdbc, json, List::of, () -> List.of((_, _) -> {
                    throw new IllegalStateException("The journal refuses the entry");
                })),
                database.tx);
        var id = insert("now()");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> failing.replay(id, "ops"))
                .hasMessage("The journal refuses the entry");

        assertThat(events.list()).extracting(FailedEvents.FailedEvent::eventId).containsExactly(id);
    }

    /** An event with two failed attempts, set aside at the given time. */
    private UUID insert(String failedAt) {
        var id = UUID.randomUUID();
        database.jdbc
                .sql("insert into platform.outbox (event_id, type, payload, attempts, last_error, failed_at) "
                        + "values (?, 'Happened', '{\"what\": \"it\"}', 2, 'broken', " + failedAt + ")")
                .param(id)
                .update();
        return id;
    }

    private List<String> rows() {
        return database.jdbc
                .sql("select outbox::text from platform.outbox order by id")
                .query(String.class)
                .list();
    }
}
