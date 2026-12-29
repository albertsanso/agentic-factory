package dev.asf.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import dev.asf.platform.kernel.DomainEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class OutboxRelayTest {

    record Happened(String what) implements DomainEvent {}

    record Unheard(String what) implements DomainEvent {}

    record Newer(String what) implements DomainEvent {}

    private static final EventTypes TYPES =
            EventTypes.of(List.of(Happened.class, Unheard.class), Set.of("Removed"));

    private final OutboxDatabase database = new OutboxDatabase();
    private final JsonMapper json = JsonMapper.builder().build();
    private final Outbox outbox = new Outbox(database.jdbc, json);
    private final RetryPolicy retry = new RetryPolicy(3, Duration.ofHours(1), Duration.ofHours(4));

    private final List<String> delivered = new ArrayList<>();
    /** Events whose text starts with "bad" fail with this, while it is set. */
    private Consumer<String> fault = what -> {
        throw new IllegalStateException("cannot handle " + what);
    };

    @BeforeEach
    void emptyOutbox() {
        database.migrate("latest");
    }

    @Test
    void manyFailingEventsDoNotStopANewOne() {
        for (var i = 0; i < 150; i++) {
            record("bad " + i);
        }
        var relay = relay(database.tx);
        relay.deliverPending();
        record("good");
        relay.deliverPending();

        assertThat(delivered).containsExactly("good");
    }

    @Test
    void anErrorAndAnUnreadablePayloadCountAsFailuresAndTheBatchGoesOn() {
        fault = what -> {
            throw new AssertionError("broken handler");
        };
        record("bad");
        database.jdbc
                .sql("insert into platform.outbox (event_id, type, payload) values (?, 'Happened', '[1]')")
                .param(UUID.randomUUID())
                .update();
        record("good");

        relay(database.tx).deliverPending();

        assertThat(delivered).containsExactly("good");
        assertThat(column("attempts", Integer.class)).containsExactly(1, 1, 0);
        assertThat(column("last_error", String.class).get(0))
                .isEqualTo("java.lang.AssertionError: broken handler");
        assertThat(column("last_error", String.class).get(1)).contains("Happened");
    }

    @Test
    void waitsBeforeARetryAndLongerEachTime() {
        record("bad");
        var relay = relay(database.tx);

        relay.deliverPending();
        relay.deliverPending();

        assertThat(column("attempts", Integer.class)).containsExactly(1);
        assertThat(secondsUntilNextAttempt()).isBetween(3500L, 3600L);

        makeDue();
        relay.deliverPending();

        assertThat(column("attempts", Integer.class)).containsExactly(2);
        assertThat(secondsUntilNextAttempt()).isBetween(7100L, 7200L);
    }

    @Test
    void deliversARetriedEventOnceItsHandlerWorks() {
        record("bad");
        var relay = relay(database.tx);
        relay.deliverPending();

        fault = null;
        relay.deliverPending();
        assertThat(delivered).isEmpty();

        makeDue();
        relay.deliverPending();

        assertThat(delivered).containsExactly("bad");
        assertThat(published()).isOne();
    }

    @Test
    void setsAnEventAsideAfterTheLastAttempt() {
        record("bad");
        var relay = relay(database.tx);
        for (var i = 0; i < 3; i++) {
            makeDue();
            relay.deliverPending();
        }

        assertThat(column("failed_at is not null", Boolean.class)).containsExactly(true);
        assertThat(column("last_error", String.class))
                .containsExactly("java.lang.IllegalStateException: cannot handle bad");

        fault = null;
        makeDue();
        relay.deliverPending();

        assertThat(delivered).isEmpty();
        assertThat(column("attempts", Integer.class)).containsExactly(3);
    }

    @Test
    void cutsALongError() {
        fault = what -> {
            throw new IllegalStateException("x\0".repeat(3000));
        };
        record("bad");

        relay(database.tx).deliverPending();

        assertThat(column("length(last_error)", Integer.class)).containsExactly(2000);
    }

    @Test
    void aFailureAfterAnotherReplicaDeliveredTheEventChangesNothing() {
        record("bad");
        // Between the rollback of the delivery and the recording of its failure, another replica delivers.
        var interrupted = new TransactionTemplate(database.transactions) {
            private boolean done;

            @Override
            public <T> T execute(TransactionCallback<T> action) throws TransactionException {
                try {
                    return super.execute(action);
                } catch (RuntimeException e) {
                    if (!done) {
                        done = true;
                        fault = null;
                        relay(database.tx).deliverPending();
                    }
                    throw e;
                }
            }
        };

        relay(interrupted).deliverPending();

        assertThat(delivered).containsExactly("bad");
        assertThat(published()).isOne();
        assertThat(column("attempts", Integer.class)).containsExactly(0);
        assertThat(column("last_error is null", Boolean.class)).containsExactly(true);
    }

    @Test
    void leavesEventsOfAnotherReleaseAloneAndTheyDoNotHoldUpTheOthers() {
        for (var i = 0; i < 150; i++) {
            database.tx.executeWithoutResult(_ -> outbox.append(new Newer("newer")));
        }
        record("good");

        relay(database.tx).deliverPending();

        assertThat(delivered).containsExactly("good");
        assertThat(published()).isOne();
        assertThat(column("attempts", Integer.class)).containsOnly(0);
        assertThat(column("failed_at is null", Boolean.class)).containsOnly(true);

        // A process of the release that knows them.
        var received = new ArrayList<String>();
        var newer = new OutboxRelay(
                database.jdbc,
                database.tx,
                json,
                List.of(new Subscription<>(Newer.class, (_, event) -> received.add(event.what()))),
                retry,
                EventTypes.of(List.of(Happened.class, Newer.class), Set.of()));
        newer.deliverPending();
        newer.deliverPending();

        assertThat(received).hasSize(150);
        assertThat(published()).isEqualTo(151);
    }

    @Test
    void aKnownEventWithoutASubscriptionAndARetiredOneCountAsDelivered() {
        database.tx.executeWithoutResult(_ -> outbox.append(new Unheard("nobody listens")));
        database.jdbc
                .sql("insert into platform.outbox (event_id, type, payload) values (?, 'Removed', '{}')")
                .param(UUID.randomUUID())
                .update();

        relay(database.tx).deliverPending();

        assertThat(published()).isEqualTo(2);
        assertThat(delivered).isEmpty();
    }

    @Test
    void refusesASubscriptionToATypeThatIsNotKnownAndARetiredTypeThatIsInUse() {
        assertThatIllegalStateException()
                .isThrownBy(() -> new OutboxRelay(
                        database.jdbc,
                        database.tx,
                        json,
                        List.of(new Subscription<>(Newer.class, (_, _) -> {})),
                        retry,
                        TYPES))
                .withMessageContaining("Newer");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> EventTypes.of(List.of(Happened.class), Set.of("Happened")))
                .withMessageContaining("Happened");
    }

    private OutboxRelay relay(TransactionTemplate tx) {
        var subscription = new Subscription<>(Happened.class, (_, event) -> {
            if (fault != null && event.what().startsWith("bad")) {
                fault.accept(event.what());
            }
            delivered.add(event.what());
        });
        return new OutboxRelay(database.jdbc, tx, json, List.of(subscription), retry, TYPES);
    }

    private void record(String what) {
        database.tx.executeWithoutResult(_ -> outbox.append(new Happened(what)));
    }

    /** Stands in for the time that passes. */
    private void makeDue() {
        database.jdbc.sql("update platform.outbox set next_attempt_at = now()").update();
    }

    private long secondsUntilNextAttempt() {
        return database.jdbc
                .sql("select extract(epoch from next_attempt_at - now())::bigint from platform.outbox")
                .query(Long.class)
                .single();
    }

    private long published() {
        return database.jdbc
                .sql("select count(*) from platform.outbox where published_at is not null")
                .query(Long.class)
                .single();
    }

    private <T> List<T> column(String expression, Class<T> type) {
        return database.jdbc
                .sql("select " + expression + " from platform.outbox order by id")
                .query(type)
                .list();
    }
}
