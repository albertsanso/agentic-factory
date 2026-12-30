package dev.asf.controlplane;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
                gated.replace("return-to: implement", "return-to: implement\n      signature: true"),
                shipped)) {
            Files.writeString(file, changed);
            assertThatThrownBy(this::start)
                    .hasStackTraceContaining("gated@1.0.0 is published with other content");
        }
    }

    @Test
    void refusesChangedIterationsOfAPublishedVersionAndGivesThemBackAsStored() throws Exception {
        var plain = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"));
        write("simple-1.0.0.yaml", plain);
        var planned = plain.replace("workflow: simple", "workflow: boxed").stripTrailing() + """

                iterations:
                  scope-approvers: [product-owner, sponsor]
                  change-approvers: [product-owner]
                """;
        var file = write("boxed-1.0.0.yaml", planned);
        start();

        // The same content again, read back from the database and compared; the order of roles says nothing.
        Files.writeString(file, planned.replace("[product-owner, sponsor]", "[sponsor, product-owner]"));
        start();

        for (var changed : List.of(
                planned.replace("change-approvers: [product-owner]", "change-approvers: [sponsor]"),
                planned.replace("[product-owner, sponsor]", "[product-owner]"),
                planned + "  signature: true\n",
                planned.substring(0, planned.indexOf("iterations:")))) {
            Files.writeString(file, changed);
            assertThatThrownBy(this::start).hasStackTraceContaining("boxed@1.0.0 is published with other content");
        }
        // A version from before the setting existed did not get it, and none can be added.
        Files.writeString(file, planned);
        write("simple-1.0.0.yaml", plain.stripTrailing() + "\niterations: { required: false }\n");
        assertThatThrownBy(this::start).hasStackTraceContaining("simple@1.0.0 is published with other content");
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

    /** Each version is held against the repositories whose work follows it, and what a project lacks is in the log. */
    @Test
    void holdsTheVersionOfAProjectAgainstItsOwnRepositoriesAndLogsWhatItLacks(CapturedOutput output) throws Exception {
        var simple = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"));
        write("simple-1.0.0.yaml", simple);
        write("covered-1.1.0.yaml", simple.replace("workflow: simple", "workflow: covered")
                        .replace("version: 1.0.0", "version: 1.1.0")
                        .stripTrailing()
                + "\n    exit:\n      fail-on: high\n      min-coverage: 80\n");
        start();
        try (var connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                var statement = connection.createStatement()) {
            statement.execute("""
                    insert into project_workflow.project
                        (key, name, risk_class, workflow_name, workflow_version, revision)
                    values ('shop', 'Shop', 'low', 'covered', '1.1.0', 1)""");
            try {
                String[] both = {
                    "--asf.sandbox.repositories.bare.url=/r/bare", "--asf.sandbox.repositories.other.url=/r/other"
                };
                // Neither belongs to the project, and the workflow of the others asks for no coverage.
                start("--asf.agents-dir=../config/agents", both);
                assertThat(output).contains("Project 'shop': Nobody approves as 'code-owner'");

                statement.execute("insert into project_workflow.project_repository values ('bare', 'shop')");
                assertThatThrownBy(() -> start("--asf.agents-dir=../config/agents", both))
                        .hasStackTraceContaining("The workflow covered@1.1.0 asks for a minimum coverage")
                        .hasStackTraceContaining("[bare]");
            } finally {
                statement.execute("truncate project_workflow.project cascade");
            }
        }
    }

    @Test
    void aDescriptionIsNotPublishedAndCanChange() throws Exception {
        var described = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"));
        assertThat(described).contains("  title: Simple without a gate\n");
        var file = write("simple-1.0.0.yaml", described);
        start();

        Files.writeString(file, described.replace("Simple without a gate", "Without a gate"));
        start();
        Files.writeString(file, described.replaceFirst("(?s)description:.*?stages:", "stages:"));
        start();

        for (var wrong : Map.of(
                        described.replace("  title:", "  name:"), "unknown setting 'name'",
                        described.replaceFirst("(?s)description:.*?stages:", "description: Simple\nstages:"),
                        "'description' must be a list of keys and values")
                .entrySet()) {
            Files.writeString(file, wrong.getKey());
            assertThatThrownBy(this::start).hasStackTraceContaining(wrong.getValue());
        }
    }

    /** A workflow without a gate still needs the roles of the policy. */
    @Test
    void warnsAboutARoleOfTheActivePolicyThatNobodyHas(CapturedOutput output) throws Exception {
        write("simple-1.0.0.yaml", Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml")));

        start();

        assertThat(output)
                .contains("No user has the approver role 'code-owner' that the active policy 1.1.0 requires from tier 2 on")
                .contains("No user has the approver role 'security' that the active policy 1.1.0 requires from tier 3 on")
                .doesNotContain("that the gate of stage 'test' of workflow simple@1.0.0");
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

    @Test
    void letsOnlyTheRequesterDecideAboutASpecificationAndNothingElse() throws Exception {
        write("simple-1.0.0.yaml", Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml")));
        var shipped = Files.readString(Path.of("../config/workflows/simple-2.0.0.yaml"));
        var file = write("simple-2.0.0.yaml", shipped);
        for (var wrong : Map.of(
                        shipped.replace("requester: 0", "code-owner: 0"),
                        "simple-2.0.0.yaml: Stage 'specify': the agent 'analyst' writes a specification, so the stage "
                                + "needs a gate with 'requester: 0' as its only approver",
                        shipped.replace("requester: 0", "requester: 1"),
                        "simple-2.0.0.yaml: Stage 'specify': the approver 'requester' must be asked from tier 0",
                        shipped.replace("requester: 0", "requester: 0\n        security: 3"),
                        "simple-2.0.0.yaml: Stage 'specify': 'requester' must be the only approver of a gate",
                        shipped.replace("code-owner: 2", "requester: 0"),
                        "simple-2.0.0.yaml: Stage 'security': only the gate of the first stage",
                        shipped.replace("agent: analyst", "agent: reviewer"),
                        "simple-2.0.0.yaml: Stage 'specify': only a specification can have the approver 'requester'")
                .entrySet()) {
            Files.writeString(file, wrong.getKey());
            assertThatThrownBy(this::start).hasStackTraceContaining(wrong.getValue());
        }
        assertThat(ports).isZero();

        Files.writeString(file, shipped);
        start();
        // The same content again, read back from the database and compared.
        start();
        assertThat(feedbackTo("simple", "2.0.0")).isEqualTo("implement");
    }

    @Test
    void publishesAWorkflowWithTasksThatNobodyFollowsWithoutChoosingIt() throws Exception {
        write("simple-1.0.0.yaml", Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml")));
        write("simple-2.0.0.yaml", Files.readString(Path.of("../config/workflows/simple-2.0.0.yaml")));
        var shipped = Files.readString(Path.of("../config/workflows/planned-1.0.0.yaml"));
        var file = write("planned-1.0.0.yaml", shipped);
        for (var wrong : Map.of(
                        shipped.replace("    agent: planner\n", "    agent: coder\n"),
                        "planned-1.0.0.yaml: Stage 'implement': 'tasks' needs a plan",
                        shipped.replace("max-parallel: 3", "max-parallel: 9"),
                        "planned-1.0.0.yaml: Stage 'implement': 'max-parallel' must be from 1 to 8",
                        shipped.replace("feedback-to: implement\n", ""),
                        "planned-1.0.0.yaml: 'feedback-to' must name 'implement'",
                        shipped.replaceFirst("stage: implement\n", "stage: plan\n"),
                        "planned-1.0.0.yaml: Stage 'test' cannot return to 'plan'")
                .entrySet()) {
            assertThat(wrong.getKey()).isNotEqualTo(shipped);
            Files.writeString(file, wrong.getKey());
            assertThatThrownBy(this::start).hasStackTraceContaining(wrong.getValue());
        }

        Files.writeString(file, shipped);
        start();
        // Read back from the database and compared, as is what was published before there were tasks.
        start();

        assertThat(published()).contains("planned@1.0.0", "simple@2.0.0");
        assertThat(current).isEqualTo("simple@2.0.0");
    }

    @Test
    void namesTheFileAndTheSettingOfAWrongStageForFeedback() throws Exception {
        var simple = Files.readString(Path.of("../config/workflows/simple-1.0.0.yaml"));
        write("simple-1.0.0.yaml", simple);
        start();

        // Published before the setting existed, it is the same version with the same content.
        start();
        assertThat(feedbackTo("simple", "1.0.0")).isNull();

        var named = simple.replace("workflow: simple", "workflow: returning");
        var file = write("returning-1.0.0.yaml", named + "feedback-to: deploy\n");
        assertThatThrownBy(this::start)
                .hasStackTraceContaining("returning-1.0.0.yaml: 'feedback-to' names the unknown stage 'deploy'");

        Files.writeString(file, review("reviewer", "feedback-to: review\n"));
        assertThatThrownBy(this::start)
                .hasStackTraceContaining("returning-1.0.0.yaml: 'feedback-to': a workflow that results in a review");

        Files.writeString(file, named + "feedback-to: test\n");
        start();
        // The same content again, read back from the database and compared.
        start();
        assertThat(feedbackTo("returning", "1.0.0")).isEqualTo("test");

        Files.writeString(file, named);
        assertThatThrownBy(this::start).hasStackTraceContaining("returning@1.0.0 is published with other content");
    }

    private static String feedbackTo(String name, String version) throws SQLException {
        try (var connection = DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                var query = connection.prepareStatement("select feedback_to from project_workflow.workflow_definition "
                        + "where name = ? and version = ?")) {
            query.setString(1, name);
            query.setString(2, version);
            try (var rows = query.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getString(1);
            }
        }
    }

    private static String review(String agent, String more) {
        return "workflow: review\nversion: 1.0.0\nresult: review\nstages:\n  - id: review\n    agent: " + agent + "\n" + more;
    }

    /** The workflow that new work followed in the last process that started. */
    private String current;

    private void start() {
        start("--asf.agents-dir=../config/agents");
    }

    private void start(String agents, String... more) {
        ApplicationListener<WebServerInitializedEvent> listener = _ -> ports++;
        var context = new SpringApplicationBuilder(ControlPlaneApplication.class)
                .listeners(listener)
                .run(java.util.stream.Stream.concat(java.util.Arrays.stream(Identities.in(identities).and(
                        "--server.port=0",
                        "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                        "--asf.workflows-dir=" + directory,
                        agents,
                        "--asf.policies-dir=../config/policies",
                        "--asf.quality-file=../config/quality.yaml")), java.util.Arrays.stream(more))
                        .toArray(String[]::new));
        current = context.getBean(dev.asf.projectworkflow.api.Workflows.class).current().ref().toString();
        context.close();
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
