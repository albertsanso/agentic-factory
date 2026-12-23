package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts the control plane several times on one database, with other agent folders each time. */
class AgentPublicationTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @TempDir
    Path directory;

    @TempDir
    static Path identities;

    /** How often a web server started. */
    private int ports;

    @BeforeAll
    static void startDatabase() {
        POSTGRES.start();
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @Test
    void startsOnlyWithValidDefinitionsThatKeepWhatIsPublished() throws Exception {
        for (var role : List.of("coder", "tester")) {
            for (var file : List.of("agent.yaml", "prompt.md")) {
                write(role + "/1.0.0/" + file, Files.readString(Path.of("../config/agents", role, "1.0.0", file)));
            }
        }
        write("coder/1.1.0/prompt.md", "You code better.\n");
        var settings = write("coder/1.1.0/agent.yaml", "model: claude-opus-5-5\ntools: [deploy]\n");

        assertThatThrownBy(this::start)
                .hasStackTraceContaining(settings.getParent() + ": There is no tool 'deploy'");
        assertThat(ports).isZero();
        assertThat(publishedIfMigrated()).isEmpty();

        Files.writeString(settings, "model: claude-unpriced\ntools: [read_file]\n");
        assertThatThrownBy(this::start).hasStackTraceContaining(
                settings.getParent() + ": There is no price for the model 'claude-unpriced'");
        assertThat(ports).isZero();
        assertThat(publishedIfMigrated()).isEmpty();

        Files.writeString(settings, "model: claude-opus-5-5\ntools: [read_file]\nchanges: keep\n");
        assertThatThrownBy(this::start)
                .hasStackTraceContaining(settings.getParent() + ": changes must be collect or discard");
        assertThat(publishedIfMigrated()).isEmpty();

        Files.writeString(settings, "model: claude-opus-5-5\ntools: [read_file]\ncontext: { tokens: 999 }\n");
        assertThatThrownBy(this::start).hasStackTraceContaining(
                settings.getParent() + ": context.tokens must be a whole number from 1000 to 50000");
        assertThat(publishedIfMigrated()).isEmpty();

        Files.writeString(settings, """
                model: claude-opus-5-5
                tools: [read_file]
                rules:
                  - tool: read_file
                    argument: path
                    deny: ["secret/**"]
                """);
        start();
        assertThat(published()).containsExactly("coder@1.0.0", "coder@1.1.0", "tester@1.0.0");

        Files.writeString(directory.resolve("coder/1.1.0/prompt.md"), "You code worse.\n");
        assertThatThrownBy(this::start).hasStackTraceContaining("coder@1.1.0 is published with other content");
        assertThat(ports).isOne();

        Files.delete(settings);
        Files.delete(directory.resolve("coder/1.1.0/prompt.md"));
        Files.delete(directory.resolve("coder/1.1.0"));
        start();
        assertThat(ports).isEqualTo(2);
        assertThat(published()).containsExactly("coder@1.0.0", "coder@1.1.0", "tester@1.0.0");
    }

    @Test
    void publishesTheShippedAgents() throws Exception {
        POSTGRES.execInContainer("createdb", "-U", POSTGRES.getUsername(), "shipped");
        var url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/shipped");

        start(url, Path.of("../config/agents"));

        assertThat(published(url)).contains(
                "coder@1.2.0", "test-reviewer@1.0.0", "test-writer@1.0.0", "tester@1.2.0");
    }

    private void start() {
        start(POSTGRES.getJdbcUrl(), directory);
    }

    private void start(String url, Path agents) {
        ApplicationListener<WebServerInitializedEvent> listener = _ -> ports++;
        new SpringApplicationBuilder(ControlPlaneApplication.class)
                .listeners(listener)
                .run(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + url,
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.workflows-dir=" + TwoStageWorkflows.in(identities),
                        "--asf.agents-dir=" + agents,
                        "--asf.risk-file=../config/risk.yaml",
                        "--asf.quality-file=../config/quality.yaml"))
                .close();
    }

    private Path write(String name, String content) throws IOException {
        var file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    private static List<String> publishedIfMigrated() {
        try {
            return published();
        } catch (SQLException e) {
            return List.of();
        }
    }

    private static List<String> published() throws SQLException {
        return published(POSTGRES.getJdbcUrl());
    }

    private static List<String> published(String url) throws SQLException {
        try (var connection = DriverManager.getConnection(
                        url, POSTGRES.getUsername(), POSTGRES.getPassword());
                var statement = connection.createStatement();
                var rows = statement.executeQuery(
                        "select role || '@' || version from agent_execution.agent_version order by role, version")) {
            var published = new ArrayList<String>();
            while (rows.next()) {
                published.add(rows.getString(1));
            }
            return published;
        }
    }
}
