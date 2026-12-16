package dev.asf.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.platform.kernel.DomainEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OutboxListenerTest {

    record Happened(String what) implements DomainEvent {}

    private final OutboxDatabase database = new OutboxDatabase();
    private final List<DomainEvent> heard = new ArrayList<>();
    private final List<DomainEvent> alsoHeard = new ArrayList<>();
    private final Outbox outbox = new Outbox(database.jdbc, JsonMapper.builder().build(), () -> List.of(
            heard::add,
            _ -> {
                throw new IllegalStateException("broken listener");
            },
            alsoHeard::add));

    @BeforeEach
    void emptyOutbox() {
        database.migrate("latest");
    }

    @Test
    void aCommittedAppendIsToldOnceAfterTheCommit() {
        database.tx.executeWithoutResult(_ -> {
            outbox.append(new Happened("a"));
            assertThat(heard).isEmpty();
        });

        assertThat(heard).containsExactly(new Happened("a"));
    }

    @Test
    void aRolledBackAppendIsNeverTold() {
        assertThatThrownBy(() -> database.tx.executeWithoutResult(_ -> {
                    outbox.append(new Happened("a"));
                    throw new IllegalStateException("roll back");
                }))
                .hasMessage("roll back");

        assertThat(heard).isEmpty();
    }

    @Test
    void aListenerThatThrowsAffectsNeitherTheCommitNorTheOthers() {
        database.tx.executeWithoutResult(_ -> outbox.append(new Happened("a")));

        assertThat(alsoHeard).containsExactly(new Happened("a"));
        assertThat(database.jdbc.sql("select count(*) from platform.outbox").query(Long.class).single())
                .isOne();
    }
}
