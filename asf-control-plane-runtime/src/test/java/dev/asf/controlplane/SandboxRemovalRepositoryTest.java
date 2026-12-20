package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.persistence.sandboxremoval.SandboxRemovalRepositoryJdbc;
import dev.asf.platform.kernel.RunId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The table of sandboxes to remove, against PostgreSQL. */
class SandboxRemovalRepositoryTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    private static JdbcClient jdbc;
    private static SandboxRemovalRepositoryJdbc repository;

    @BeforeAll
    static void start() {
        POSTGRES.start();
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("agent_execution")
                .defaultSchema("agent_execution")
                .locations("classpath:db/migration/agent_execution")
                .load()
                .migrate();
        jdbc = JdbcClient.create(
                new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        repository = new SandboxRemovalRepositoryJdbc(jdbc);
    }

    @AfterAll
    static void stop() {
        POSTGRES.stop();
    }

    @Test
    void aTakenRowIsNotTakenAgainBeforeItIsDueAndThenIsDueAgain() {
        var run = insertDue(1);

        assertThat(repository.takeDue()).hasValueSatisfying(r -> assertThat(r.runId().value()).isEqualTo(run));
        assertThat(repository.takeDue()).isEmpty();

        jdbc.sql("update agent_execution.sandbox_removal set due_at = now() - interval '1 second' where run_id = ?")
                .param(run)
                .update();
        assertThat(repository.takeDue()).isPresent();
    }

    @Test
    void aRowThatIsNotDueIsNotTaken() {
        var run = UUID.randomUUID();
        SandboxRemovalRepositoryJdbc.record(jdbc, new RunId(run), 1);

        assertThat(repository.takeDue()).isEmpty();
        // The recording is idempotent.
        SandboxRemovalRepositoryJdbc.record(jdbc, new RunId(run), 1);
        assertThat(count(run)).isEqualTo(1);
    }

    @Test
    void twoCallersAtOnceTakeDifferentRows() throws Exception {
        var first = insertDue(1);
        var second = insertDue(1);
        var taken = Collections.synchronizedList(new ArrayList<UUID>());
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var futures = new ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < 2; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    repository.takeDue().ifPresent(r -> taken.add(r.runId().value()));
                    return null;
                }));
            }
            start.countDown();
            for (var f : futures) {
                f.get();
            }
        }

        assertThat(taken).containsExactlyInAnyOrder(first, second);
    }

    @Test
    void aRemovalWithinTwoMinutesKeepsTheRowUntilThenAndALaterOneDeletesIt() {
        var run = UUID.randomUUID();
        SandboxRemovalRepositoryJdbc.record(jdbc, new RunId(run), 3);

        repository.removed(new RunId(run), 3);

        assertThat(count(run)).isEqualTo(1);
        assertThat(jdbc.sql("""
                                select due_at = recorded_at + interval '2 minutes'
                                from agent_execution.sandbox_removal where run_id = ?""")
                        .param(run)
                        .query(Boolean.class)
                        .single())
                .isTrue();

        jdbc.sql("update agent_execution.sandbox_removal set recorded_at = recorded_at - interval '3 minutes' "
                        + "where run_id = ?")
                .param(run)
                .update();
        repository.removed(new RunId(run), 3);

        assertThat(count(run)).isZero();
    }

    private static UUID insertDue(int attempt) {
        var run = UUID.randomUUID();
        jdbc.sql("insert into agent_execution.sandbox_removal (run_id, attempt, due_at) "
                        + "values (?, ?, now() - interval '1 second')")
                .param(run)
                .param(attempt)
                .update();
        return run;
    }

    private static long count(UUID run) {
        return jdbc.sql("select count(*) from agent_execution.sandbox_removal where run_id = ?")
                .param(run)
                .query(Long.class)
                .single();
    }
}
