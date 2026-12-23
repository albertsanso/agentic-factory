package dev.asf.controlplane;

import dev.asf.platform.kernel.Patch;
import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.platform.kernel.WorkItemId;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Upgrades a database that holds runs and imported changes from before artifacts. */
class ArtifactMigrationTest {

    private static final Path SCRIPT = Path.of("../scripts/backfill-artifacts.sql");
    private static final Path MIGRATION = Path.of(
            "../asf-knowledge/asf-knowledge-persistence/src/main/resources/db/migration/knowledge/V2__backfill_artifacts.sql");

    private static final UUID ROUNDS = new UUID(0, 1);
    private static final UUID NOTHING = new UUID(0, 2);
    private static final UUID IMPORTED = new UUID(0, 3);

    @TempDir
    Path identities;

    @Test
    void theScriptIsTheMigration() throws Exception {
        assertThat(Files.readString(SCRIPT)).isEqualTo(Files.readString(MIGRATION));
    }

    @Test
    void copiesOutputsAndPatchesSoThatTheResultsStayTheSameAndTheScriptAddsNothingTwice() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:17-alpine")) {
            postgres.start();
            migrate(postgres, "agent_execution", "latest");
            migrate(postgres, "knowledge", "1");
            execute(postgres, """
                    insert into agent_execution.run
                        (id, work_item_id, stage, agent_role, repository, instructions, status, attempt, output,
                         base_commit, patch, agent_version, requested_at)
                    values
                        (gen_random_uuid(), '%1$s', 'implement', 'coder', 'demo', 'x', 'SUCCEEDED', 1, 'first',
                            'abc', 'patch one', '1.0.0', '2026-01-01 10:00:00+00'),
                        (gen_random_uuid(), '%1$s', 'test', 'tester', 'demo', 'x', 'DEFECTS_FOUND', 1, 'defect',
                            'abc', 'patch one', '1.0.0', '2026-01-01 10:01:00+00'),
                        (gen_random_uuid(), '%1$s', 'implement', 'coder', 'demo', 'x', 'SUCCEEDED', 2, 'second',
                            'abc', 'patch two', '1.0.0', '2026-01-01 10:02:00+00'),
                        (gen_random_uuid(), '%1$s', 'test', 'tester', 'demo', 'x', 'FAILED', 1, null,
                            null, null, '1.0.0', '2026-01-01 10:03:00+00'),
                        (gen_random_uuid(), '%2$s', 'implement', 'coder', 'demo', 'x', 'SUCCEEDED', 1, null,
                            null, null, '1.0.0', '2026-01-01 10:00:00+00'),
                        (gen_random_uuid(), '%2$s', 'test', 'tester', 'demo', 'x', 'RUNNING', 1, null,
                            null, null, '1.0.0', '2026-01-01 10:01:00+00'),
                        (gen_random_uuid(), '%3$s', 'implement', 'coder', 'demo', 'x', 'SUCCEEDED', 1, 'before',
                            'abc', 'patch before', '1.0.0', '2026-01-01 10:00:00+00');
                    insert into agent_execution.imported_change (import_id, work_item_id, base_commit, patch, three_way, imported_at)
                    values
                        (gen_random_uuid(), '%1$s', 'def', 'patch of the branch', true, '2026-01-01 10:04:00+00'),
                        (gen_random_uuid(), '%3$s', 'old', 'patch that is older', false, '2025-12-31 10:00:00+00')
                    """.formatted(ROUNDS, NOTHING, IMPORTED));

            try (var context = new SpringApplicationBuilder(ControlPlaneApplication.class)
                    .run(Identities.in(identities).and(
                            "--server.port=0",
                            "--spring.datasource.url=" + postgres.getJdbcUrl(),
                            "--spring.datasource.username=" + postgres.getUsername(),
                            "--spring.datasource.password=" + postgres.getPassword(),
                            "--asf.workflows-dir=../config/workflows",
                            "--asf.agents-dir=../config/agents",
                            "--asf.artifact-types-dir=../config/artifact-types",
                            "--asf.policies-dir=../config/policies",
                            "--asf.quality-file=../config/quality.yaml"))) {
                var results = context.getBean(StageResults.class);

                // What the readers answered before: the latest report of each stage in the order in which these
                // were written, and the newest change.
                var rounds = results.of(new WorkItemId(ROUNDS));
                assertThat(rounds.reports())
                        .containsExactly(
                                new StageOutput("test", "tester", "defect", true),
                                new StageOutput("implement", "coder", "second", false));
                assertThat(rounds.changes()).contains(new CodeChange("def", Patch.of("patch of the branch".getBytes()), true));
                var nothing = results.of(new WorkItemId(NOTHING));
                assertThat(nothing.reports()).containsExactly(new StageOutput("implement", "coder", "", false));
                assertThat(nothing.changes()).isEmpty();
                // The import is older than the run, which wins.
                assertThat(results.of(new WorkItemId(IMPORTED)).changes())
                        .contains(new CodeChange("abc", Patch.of("patch before".getBytes()), false));
                assertThat(rows(postgres, "select type || ' ' || stage || ' v' || version from knowledge.artifact "
                                + "where work_item_id = '" + ROUNDS + "' order by seq"))
                        .containsExactly(
                                "legacy-report implement v1",
                                "legacy-report test v1",
                                "legacy-report implement v2",
                                "change-set implement v1",
                                "change-set test v1",
                                "change-set implement v2",
                                "change-set delivery v1");

                var before = count(postgres);
                // Run again, as an operator does after an upgrade that follows a rollback.
                execute(postgres, Files.readString(SCRIPT));
                assertThat(count(postgres)).isEqualTo(before);

                // A run that finished while the older release was back writes only the old columns.
                execute(postgres, """
                        insert into agent_execution.run
                            (id, work_item_id, stage, agent_role, repository, instructions, status, attempt, output,
                             base_commit, patch, agent_version, requested_at)
                        values (gen_random_uuid(), '%s', 'implement', 'coder', 'demo', 'x', 'SUCCEEDED', 1, 'late',
                            'abc', 'late patch', '1.0.0', now())""".formatted(NOTHING));
                execute(postgres, Files.readString(SCRIPT));
                assertThat(count(postgres)).isEqualTo(before + 2);
                assertThat(results.of(new WorkItemId(NOTHING)).reports())
                        .containsExactly(new StageOutput("implement", "coder", "late", false));
                assertThat(results.of(new WorkItemId(NOTHING)).changes())
                        .contains(new CodeChange("abc", Patch.of("late patch".getBytes()), false));
                execute(postgres, Files.readString(SCRIPT));
                assertThat(count(postgres)).isEqualTo(before + 2);
            }
        }
    }

    private static void migrate(PostgreSQLContainer postgres, String schema, String target) {
        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration/" + schema)
                .target(target)
                .load()
                .migrate();
    }

    private static long count(PostgreSQLContainer postgres) throws SQLException {
        return Long.parseLong(rows(postgres, "select count(*) from knowledge.artifact").getFirst());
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
