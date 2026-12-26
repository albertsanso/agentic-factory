package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Upgrades a database that holds runs from before their traces. */
class RunTraceMigrationTest {

    @Test
    void fillsTheLatestAttemptAndTheAttemptOfEachModelCall() throws SQLException {
        try (var postgres = new PostgreSQLContainer("postgres:17-alpine")) {
            postgres.start();
            migrate(postgres, "24");
            // Runs a: one attempt, b: two, c: two without content, d: never claimed.
            execute(postgres, """
                    insert into agent_execution.run (id, work_item_id, stage, agent_role, agent_version, repository,
                            instructions, status, attempt, claimed_at, ended_at)
                    select ('00000000-0000-0000-0000-00000000000' || n)::uuid, gen_random_uuid(), 'implement',
                           'coder', '1.0.0', 'demo', 'x', status, attempt, claimed::timestamptz, ended::timestamptz
                    from (values
                        ('a', 'SUCCEEDED', 1, '2026-01-01T10:00:00Z', '2026-01-01T10:01:00Z'),
                        ('b', 'FAILED', 2, '2026-01-01T11:00:00Z', '2026-01-01T11:01:00Z'),
                        ('c', 'RUNNING', 2, '2026-01-01T12:00:00Z', null),
                        ('d', 'QUEUED', 0, null, null)) v (n, status, attempt, claimed, ended)
                    """);
            execute(postgres, """
                    insert into agent_execution.model_call (id, run_id, answered_at)
                    select ('10000000-0000-0000-0000-00000000000' || n)::uuid,
                           ('00000000-0000-0000-0000-00000000000' || run)::uuid, now()
                    from (values (1, 'a'), (2, 'b'), (3, 'b'), (4, 'c')) v (n, run)
                    """);
            // Call 2 has content, with a null character, and is a summary; call 3 has none, and its run had two attempts.
            execute(postgres, """
                    insert into agent_execution.model_call_content (call_id, run_id, work_item_id, attempt,
                            first_turn, answered_at, sha256, content, omitted)
                    values
                        ('10000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-00000000000b',
                            gen_random_uuid(), 1, 0, now(), 'h',
                            convert_to('{"turns":[{"user":"a\\u0000"}],"answer":{"replacesTurnsBefore":3,"toolCalls":[]}}',
                                'UTF8'), null),
                        ('10000000-0000-0000-0000-000000000004', '00000000-0000-0000-0000-00000000000c',
                            gen_random_uuid(), 2, 0, now(), 'h', '', 'too large')
                    """);

            migrate(postgres, "latest");

            assertThat(rows(postgres, """
                            select right(run_id::text, 1) || ' ' || attempt || ' ' || (claimed_at is not null) || ' '
                                   || (ended_at is not null)
                            from agent_execution.run_attempt order by run_id"""))
                    .containsExactly("a 1 true true", "b 2 true true", "c 2 true false");
            assertThat(rows(postgres, """
                            select right(id::text, 1) || ' ' || coalesce(attempt::text, '-') || ' ' || shortened
                            from agent_execution.model_call order by id"""))
                    .containsExactly("1 1 false", "2 1 true", "3 - false", "4 2 false");
        }
    }

    private static void migrate(PostgreSQLContainer postgres, String target) {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas("agent_execution")
                .defaultSchema("agent_execution")
                .locations("classpath:db/migration/agent_execution")
                .target(target)
                .load()
                .migrate();
    }

    private static void execute(PostgreSQLContainer postgres, String sql) throws SQLException {
        try (var connection = DriverManager.getConnection(
                        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static List<String> rows(PostgreSQLContainer postgres, String sql) throws SQLException {
        try (var connection = DriverManager.getConnection(
                        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                var result = connection.createStatement().executeQuery(sql)) {
            var rows = new ArrayList<String>();
            while (result.next()) {
                rows.add(result.getString(1));
            }
            return rows;
        }
    }
}
