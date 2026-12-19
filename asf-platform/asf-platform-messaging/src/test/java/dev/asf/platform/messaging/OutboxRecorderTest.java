package dev.asf.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.platform.kernel.DomainEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OutboxRecorderTest {

    record Happened(String what) implements DomainEvent {}

    private final OutboxDatabase database = new OutboxDatabase();
    private final List<UUID> recorded = new ArrayList<>();
    private boolean refuse;
    private final Outbox outbox = new Outbox(
            database.jdbc, JsonMapper.builder().build(), List::of, () -> List.of((id, event) -> {
                recorded.add(id);
                if (refuse) {
                    throw new IllegalStateException("The journal refuses the entry");
                }
            }));

    @BeforeEach
    void emptyOutbox() {
        database.migrate("latest");
        database.jdbc.sql("create table if not exists public.state (x int)").update();
        database.jdbc.sql("truncate public.state").update();
    }

    @Test
    void aRecorderHearsTheIdThatTheOutboxStored() {
        database.tx.executeWithoutResult(_ -> outbox.append(new Happened("a")));

        assertThat(recorded).hasSize(1);
        assertThat(database.jdbc.sql("select event_id from platform.outbox").query(UUID.class).single())
                .isEqualTo(recorded.getFirst());
    }

    @Test
    void aRecorderThatFailsLeavesNeitherStateNorEvent() {
        refuse = true;

        assertThatThrownBy(() -> database.tx.executeWithoutResult(_ -> {
                    database.jdbc.sql("insert into public.state values (1)").update();
                    outbox.append(new Happened("a"));
                }))
                .hasMessage("The journal refuses the entry");

        assertThat(count("public.state")).isZero();
        assertThat(count("platform.outbox")).isZero();
    }

    @Test
    void aRolledBackTransactionLeavesNoEntry() {
        var entries = new ArrayList<UUID>();
        var transactional = new Outbox(
                database.jdbc, JsonMapper.builder().build(), List::of, () -> List.of((id, event) -> {
                    database.jdbc.sql("insert into public.state values (2)").update();
                    entries.add(id);
                }));

        assertThatThrownBy(() -> database.tx.executeWithoutResult(_ -> {
                    transactional.append(new Happened("a"));
                    throw new IllegalStateException("roll back");
                }))
                .hasMessage("roll back");

        assertThat(entries).hasSize(1);
        assertThat(count("public.state")).isZero();
        assertThat(count("platform.outbox")).isZero();
    }

    private long count(String table) {
        return database.jdbc.sql("select count(*) from " + table).query(Long.class).single();
    }
}
