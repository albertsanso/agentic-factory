package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Upgrades a database that holds runs from before agent versions. */
class AgentPinMigrationTest {

    @Test
    void pinsEveryWorkItemThatHasRunsToTheFirstVersionOfEachRoleItRan() throws SQLException {
        try (var postgres = new PostgreSQLContainer("postgres:17-alpine")) {
            postgres.start();
            migrate(postgres, "8");
            execute(postgres, """
                    insert into agent_execution.run
                        (id, work_item_id, stage, agent_role, repository, instructions, status)
                    values
                        (gen_random_uuid(), '00000000-0000-0000-0000-000000000001', 'implement', 'coder', 'demo',
                            'x', 'SUCCEEDED'),
                        (gen_random_uuid(), '00000000-0000-0000-0000-000000000001', 'implement', 'coder', 'demo',
                            'x', 'FAILED'),
                        (gen_random_uuid(), '00000000-0000-0000-0000-000000000001', 'test', 'tester', 'demo',
                            'x', 'QUEUED'),
                        (gen_random_uuid(), '00000000-0000-0000-0000-000000000002', 'implement', 'coder', 'demo',
                            'x', 'RUNNING')
                    """);

            migrate(postgres, "latest");

            assertThat(rows(postgres, "select right(work_item_id::text, 1) || ' ' || role || '@' || version "
                            + "from agent_execution.agent_pin order by work_item_id, role"))
                    .containsExactly("1 coder@1.0.0", "1 tester@1.0.0", "2 coder@1.0.0");
            assertThat(rows(postgres, "select agent_version from agent_execution.run"))
                    .containsExactly("1.0.0", "1.0.0", "1.0.0", "1.0.0");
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
                var statement = connection.createStatement();
                var rows = statement.executeQuery(sql)) {
            var values = new ArrayList<String>();
            while (rows.next()) {
                values.add(rows.getString(1));
            }
            return values;
        }
    }
}
