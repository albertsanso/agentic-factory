package dev.asf.controlplane;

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
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Starts the control plane several times on one database, with other workflow files each time. */
@ExtendWith(OutputCaptureExtension.class)
class WorkflowPublicationTest {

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
        var shipped = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"));
        var first = write("simple-1.0.0.yaml", shipped);
        var second = write("simple-1.1.0.yaml", shipped.replace("1.0.0", "1.1.0"));
        var third = write("simple-1.2.0.yaml", shipped.replace("1.0.0", "1.2.0").replace("tester", "releaser"));

        assertThatThrownBy(this::start)
                .hasStackTraceContaining("simple-1.2.0.yaml: Stage 'test' names the unknown agent role 'releaser'");
        assertThat(ports).isZero();
        assertThat(published()).containsExactly("simple@1.0.0");

        Files.delete(third);
        Files.writeString(first, shipped.replace("max-rounds: 3", "max-rounds: 4"));
        assertThatThrownBy(this::start)
                .hasStackTraceContaining("simple@1.0.0 is published with other content. A change needs a new version.");
        assertThat(ports).isZero();
        assertThat(published()).containsExactly("simple@1.0.0");

        // Comments and formatting are not content.
        Files.writeString(first, "# The delivery process\n\n" + shipped);
        start();
        assertThat(ports).isOne();
        assertThat(published()).containsExactly("simple@1.0.0", "simple@1.1.0");

        Files.delete(second);
        start();
        assertThat(published()).containsExactly("simple@1.0.0", "simple@1.1.0");
    }

    @Test
    void refusesAChangedGateOfAPublishedVersionAndGivesItBackAsStored() throws Exception {
        var shipped = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"))
                .replace("workflow: simple", "workflow: gated");
        write("simple-1.0.0.yaml", Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml")));
        var gated = shipped.stripTrailing() + """

                    gate:
                      return-to: implement
                      approvers:
                        code-owner: 2
                        security: 3
                """;
        var file = write("gated-1.0.0.yaml", gated);
        start();

        // The same content again, read back from the database and compared.
        start();

        for (var changed : List.of(
                gated.replace("security: 3", "security: 2"),
                gated.replace("return-to: implement", "return-to: test"),
                shipped)) {
            Files.writeString(file, changed);
            assertThatThrownBy(this::start)
                    .hasStackTraceContaining("gated@1.0.0 is published with other content");
        }
    }

    @Test
    void refusesChangedExitCriteriaOfAPublishedVersionAndGivesThemBackAsStored() throws Exception {
        var checked = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"))
                        .replace("workflow: simple", "workflow: checked")
                        .stripTrailing()
                + """

                    exit:
                      checks: [secrets, tests]
                      fail-on: high
                      min-coverage: 80
                """;
        write("simple-1.0.0.yaml", Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml")));
        var file = write("checked-1.0.0.yaml", checked);
        start();

        // The same content again, read back from the database and compared.
        start();

        for (var changed : List.of(
                checked.replace("fail-on: high", "fail-on: low"),
                checked.replace("[secrets, tests]", "[secrets]"),
                checked.replace("min-coverage: 80", "min-coverage: 70"))) {
            Files.writeString(file, changed);
            assertThatThrownBy(this::start)
                    .hasStackTraceContaining("checked@1.0.0 is published with other content");
        }
    }

    @Test
    void doesNotStartWhenNewWorkAsksForACoverageThatARepositoryCannotMeasure() throws Exception {
        var asking = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"))
                        .replace("workflow: simple", "workflow: covered")
                        .stripTrailing()
                + """

                    exit:
                      fail-on: high
                      min-coverage: 80
                """;
        write("simple-1.0.0.yaml", Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml")));
        write("covered-1.0.0.yaml", asking);

        assertThatThrownBy(() -> start(
                        "--asf.agents-dir=../config/agents",
                        "--asf.workflow=covered",
                        "--asf.sandbox.repositories.bare.url=/r/bare"))
                .hasStackTraceContaining("minimum coverage")
                .hasStackTraceContaining("[bare]");
    }

    @Test
    void storesNothingOfAStartThatFails() throws Exception {
        var shipped = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"));
        write("strict-1.0.0.yaml", shipped.replace("workflow: simple", "workflow: strict"));
        write("simple-1.0.0.yaml", shipped.replace("max-rounds: 3", "max-rounds: 4"));
        var before = publishedIfMigrated();

        assertThatThrownBy(this::start).hasStackTraceContaining("A change needs a new version");

        assertThat(published()).isEqualTo(before.isEmpty() ? List.of("simple@1.0.0") : before);
    }

    @Test
    void refusesARoleThatHasNoVersion() throws Exception {
        write("simple-1.0.0.yaml", Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml")));
        var agents = Files.createDirectory(directory.resolve("agents"));
        for (var file : List.of("agent.yaml", "prompt.md")) {
            var coder = Files.createDirectories(agents.resolve("coder/1.0.0"));
            Files.copy(Path.of("../config/agents/coder/1.0.0", file), coder.resolve(file));
        }
        // A folder of a role without a version.
        Files.createDirectory(agents.resolve("tester"));

        assertThatThrownBy(() -> start("--asf.agents-dir=" + agents))
                .hasStackTraceContaining("simple-1.0.0.yaml: Stage 'test' names the unknown agent role 'tester'");
    }

    @Test
    void startsReviewsOnlyWithAWorkflowThatCanReview(CapturedOutput output) throws Exception {
        var simple = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"));
        write("simple-1.0.0.yaml", simple);
        // Published before results could be named: the same content when it is read again.
        start();
        assertThat(output).contains("Reviews of pull requests are not available", "workflow 'review'");

        var file = write("review-1.0.0.yaml", review("reviewer", ""));
        start();
        assertThat(published()).contains("review@1.0.0", "simple@1.0.0");

        Files.writeString(file, review("coder", "").replace("1.0.0", "1.1.0"));
        assertThatThrownBy(this::start)
                .hasStackTraceContaining("review-1.0.0.yaml: Stage 'review': the agent 'coder' keeps its changes");

        Files.writeString(file, review("reviewer", "").replace("result: review\n", "").replace("1.0.0", "1.2.0"));
        assertThatThrownBy(this::start)
                .hasStackTraceContaining("The workflow 'review' that asf.review-workflow (ASF_REVIEW_WORKFLOW)");

        Files.writeString(file, review("reviewer", "    gate:\n      return-to: review\n      approvers:\n"
                + "        code-owner: 2\n").replace("1.0.0", "1.3.0"));
        assertThatThrownBy(this::start)
                .hasStackTraceContaining("review-1.0.0.yaml: Stage 'review': a workflow that results in a review");

        Files.delete(file);
        assertThatThrownBy(() -> start("--asf.agents-dir=../config/agents", "--asf.review-workflow=simple"))
                .hasStackTraceContaining("The workflow 'simple' that asf.review-workflow (ASF_REVIEW_WORKFLOW)");
    }

    @Test
    void refusesRequestsForTestsOnlyWithoutTheirWorkflow(CapturedOutput output) throws Exception {
        write("simple-1.0.0.yaml", Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml")));

        start();
        assertThat(output).contains("Tests cannot be requested", "workflow 'tests'");

        write("tests-1.0.0.yaml", review("reviewer", "").replace("workflow: review", "workflow: tests"));
        assertThatThrownBy(this::start)
                .hasStackTraceContaining("The workflow 'tests' that asf.tests-workflow (ASF_TESTS_WORKFLOW)");
    }

    private static String review(String agent, String more) {
        return "workflow: review\nversion: 1.0.0\nresult: review\nstages:\n  - id: review\n    agent: " + agent + "\n" + more;
    }

    private void start() {
        start("--asf.agents-dir=../config/agents");
    }

    private void start(String agents, String... more) {
        ApplicationListener<WebServerInitializedEvent> listener = _ -> ports++;
        new SpringApplicationBuilder(ControlPlaneApplication.class)
                .listeners(listener)
                .run(java.util.stream.Stream.concat(java.util.Arrays.stream(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.workflows-dir=" + directory,
                        agents,
                        "--asf.risk-file=../config/risk.yaml",
                        "--asf.quality-file=../config/quality.yaml")), java.util.Arrays.stream(more))
                        .toArray(String[]::new))
                .close();
    }

    private Path write(String name, String content) throws IOException {
        return Files.writeString(directory.resolve(name), content);
    }

    private static List<String> publishedIfMigrated() {
        try {
            return published();
        } catch (SQLException e) {
            return List.of();
        }
    }

    private static List<String> published() throws SQLException {
        try (var connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                var statement = connection.createStatement();
                var rows = statement.executeQuery("select name || '@' || version "
                        + "from project_workflow.workflow_definition order by name, version")) {
            var published = new ArrayList<String>();
            while (rows.next()) {
                published.add(rows.getString(1));
            }
            return published;
        }
    }
}
