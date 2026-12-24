package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The type that an agent version produces must be a published artifact type. */
class AgentProducesTest {

    @TempDir
    Path agents;

    @TempDir
    Path identities;

    private int ports;

    @Test
    void publishesTheShippedVersionsAndRefusesATypeThatIsNotPublished() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:17-alpine")) {
            postgres.start();
            for (var role : List.of("coder", "tester")) {
                for (var version : List.of("1.0.0", "1.1.0")) {
                    for (var file : List.of("agent.yaml", "prompt.md")) {
                        write(role + "/" + version + "/" + file,
                                Files.readString(Path.of("../config/agents", role, version, file)));
                    }
                }
            }
            var settings = write("coder/1.2.0/agent.yaml", """
                    model: claude-opus-5-5
                    tools: [read_file]
                    produces:
                      type: sketch
                      version: 1.0.0
                    """);
            write("coder/1.2.0/prompt.md", "You plan.\n");

            assertThatThrownBy(() -> start(postgres))
                    .hasStackTraceContaining("coder@1.2.0 produces sketch@1.0.0, which is not a published artifact type");
            assertThat(ports).isZero();

            Files.writeString(settings, Files.readString(settings).replace("sketch", "report"));
            start(postgres);

            assertThat(ports).isOne();
            assertThat(published(postgres))
                    .containsExactly("coder@1.0.0", "coder@1.1.0", "coder@1.2.0", "tester@1.0.0", "tester@1.1.0");
            assertThat(produces(postgres)).containsExactly("report@1.0.0", "report@1.0.0");
        }
    }

    private void start(PostgreSQLContainer postgres) {
        ApplicationListener<WebServerInitializedEvent> listener = _ -> ports++;
        new SpringApplicationBuilder(ControlPlaneApplication.class)
                .listeners(listener)
                .run(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + postgres.getJdbcUrl(),
                        "--spring.datasource.username=" + postgres.getUsername(),
                        "--spring.datasource.password=" + postgres.getPassword(),
                        "--asf.workflows-dir=" + TwoStageWorkflows.in(identities),
                        "--asf.agents-dir=" + agents,
                        "--asf.artifact-types-dir=../config/artifact-types",
                        "--asf.policies-dir=../config/policies",
                        "--asf.quality-file=../config/quality.yaml"))
                .close();
    }

    private Path write(String name, String content) throws IOException {
        var file = agents.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    private static List<String> published(PostgreSQLContainer postgres) throws Exception {
        return rows(postgres, "select role || '@' || version from agent_execution.agent_version order by role, version");
    }

    /** What the stored settings of the shipped 1.1.0 versions say. */
    private static List<String> produces(PostgreSQLContainer postgres) throws Exception {
        return rows(postgres, """
                select (settings::json -> 'produces' ->> 'type') || '@' || (settings::json -> 'produces' ->> 'version')
                from agent_execution.agent_version where version = '1.1.0' order by role""");
    }

    private static List<String> rows(PostgreSQLContainer postgres, String sql) throws Exception {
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
