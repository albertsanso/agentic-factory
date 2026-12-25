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
    void releasesTheHighestVersionOfARoleOnlyWhenItHasNone() throws Exception {
        POSTGRES.execInContainer("createdb", "-U", POSTGRES.getUsername(), "released");
        var url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/released");
        var agents = directory.resolve("released");
        definition(agents, "coder/1.9.0", "");
        definition(agents, "coder/1.10.0", "");
        definition(agents, "reviewer/1.0.0", "changes: discard\n");
        definition(agents, "tester/1.0.0", "");

        start(url, agents);
        assertThat(releases(url)).containsExactly("coder@1.10.0 null", "reviewer@1.0.0 null", "tester@1.0.0 null");

        // As the previous release leaves a database: versions, and nothing released.
        try (var connection = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
                var statement = connection.createStatement()) {
            statement.execute("delete from agent_execution.agent_release");
        }
        start(url, agents);
        assertThat(releases(url)).containsExactly("coder@1.10.0 null", "reviewer@1.0.0 null", "tester@1.0.0 null");

        definition(agents, "coder/1.11.0", "");
        start(url, agents);
        assertThat(published(url)).contains("coder@1.11.0");
        assertThat(releases(url)).containsExactly("coder@1.10.0 null", "reviewer@1.0.0 null", "tester@1.0.0 null");

        definition(agents, "reviewer/1.1.0", "");
        assertThatThrownBy(() -> start(url, agents)).hasStackTraceContaining(
                "reviewer@1.1.0: changes is collect, but discard in the released version 1.0.0 of the role reviewer");
        assertThat(published(url)).doesNotContain("reviewer@1.1.0");
    }

    @Test
    void publishesTheShippedAgents() throws Exception {
        POSTGRES.execInContainer("createdb", "-U", POSTGRES.getUsername(), "shipped");
        var url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/shipped");

        start(url, Path.of("../config/agents"));

        assertThat(published(url)).contains(
                "analyst@1.0.0", "coder@1.2.0", "planner@1.0.0", "test-reviewer@1.0.0", "test-writer@1.0.0", "tester@1.2.0",
                "tester@1.3.0");
    }

    /** The Tester stays the one that people chose; the Analyst is new and needs no choice. */
    @Test
    void anUpgradeReleasesTheAnalystAndLeavesTheTester() throws Exception {
        POSTGRES.execInContainer("createdb", "-U", POSTGRES.getUsername(), "upgraded");
        var url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/upgraded");
        start(url, Path.of(TwoStageWorkflows.agentsIn(directory)));
        assertThat(releases(url)).contains("tester@1.2.0 null").noneMatch(release -> release.startsWith("analyst"));

        start(url, Path.of("../config/agents"));

        assertThat(published(url)).contains("analyst@1.0.0", "tester@1.3.0");
        assertThat(releases(url)).contains("analyst@1.0.0 null", "planner@1.0.0 null", "tester@1.2.0 null");
        assertThat(releases(url)).doesNotContain("tester@1.3.0 null");
    }

    @Test
    void aRestartKeepsAReleasedVersionThatNoFolderHasAndPublishesALaterFolderNextToIt() throws Exception {
        POSTGRES.execInContainer("createdb", "-U", POSTGRES.getUsername(), "portal");
        var url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/portal");
        var agents = directory.resolve("portal");
        definition(agents, "coder/1.3.0", "");
        definition(agents, "reviewer/1.0.0", "changes: discard\n");
        definition(agents, "tester/1.0.0", "");
        start(url, agents, context -> {
            var commands = context.getBean(org.albertsanso.commons.command.CommandBus.class);
            assertThat(commands.push(new dev.asf.agentexecution.core.application.publishagentversion
                                    .PublishAgentVersionCommand(
                                            "coder",
                                            "1.3.0",
                                            new dev.asf.agentexecution.core.VersionChanges(
                                                    "You work well.", null, null, null, null, null),
                                            "ann",
                                            "why"))
                            .isSuccess())
                    .isTrue();
            assertThat(commands.push(new dev.asf.agentexecution.core.application.releaseagentversion
                                    .ReleaseAgentVersionCommand("coder", "1.3.1000", "ann", "why"))
                            .isSuccess())
                    .isTrue();
        });

        definition(agents, "coder/1.3.1", "");
        definition(agents, "coder/1.4.0", "");
        start(url, agents);

        assertThat(published(url)).contains("coder@1.3.0", "coder@1.3.1", "coder@1.3.1000", "coder@1.4.0");
        assertThat(releases(url)).contains("coder@1.3.0 null", "coder@1.3.1000 ann").hasSize(4);

        definition(agents, "coder/1.4.1000", "");
        assertThatThrownBy(() -> start(url, agents))
                .hasStackTraceContaining(agents.resolve("coder/1.4.1000") + ": the last number is 1000 or more");
        assertThat(published(url)).doesNotContain("coder@1.4.1000");
    }

    private static void definition(Path agents, String version, String settings) throws IOException {
        var folder = Files.createDirectories(agents.resolve(version));
        Files.writeString(folder.resolve("agent.yaml"), "model: claude-opus-5-5\ntools: [read_file]\n" + settings);
        Files.writeString(folder.resolve("prompt.md"), "You work.\n");
    }

    private static List<String> releases(String url) throws SQLException {
        try (var connection = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
                var statement = connection.createStatement();
                var rows = statement.executeQuery("""
                        select role || '@' || version || ' ' || coalesce(released_by, 'null')
                        from agent_execution.agent_release order by role, sequence""")) {
            var releases = new ArrayList<String>();
            while (rows.next()) {
                releases.add(rows.getString(1));
            }
            return releases;
        }
    }

    private void start() {
        start(POSTGRES.getJdbcUrl(), directory);
    }

    private void start(String url, Path agents) {
        start(url, agents, _ -> {});
    }

    private void start(
            String url,
            Path agents,
            java.util.function.Consumer<org.springframework.context.ConfigurableApplicationContext> whileRunning) {
        ApplicationListener<WebServerInitializedEvent> listener = _ -> ports++;
        try (var context = new SpringApplicationBuilder(ControlPlaneApplication.class)
                .listeners(listener)
                .run(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + url,
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.workflows-dir=" + TwoStageWorkflows.in(identities),
                        "--asf.agents-dir=" + agents,
                        "--asf.policies-dir=../config/policies",
                        "--asf.quality-file=../config/quality.yaml"))) {
            whileRunning.accept(context);
        }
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
