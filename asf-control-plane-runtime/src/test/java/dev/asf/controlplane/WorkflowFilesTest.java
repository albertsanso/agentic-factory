package dev.asf.controlplane;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.ReleaseRules;
import dev.asf.projectworkflow.core.DeclaredWorkflow;
import dev.asf.projectworkflow.core.WorkflowDescription;
import dev.asf.projectworkflow.core.InvalidWorkflowException;
import dev.asf.projectworkflow.core.domain.model.Exit;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.IterationRules;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.Tasks;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowFilesTest {

    private static final Path SHIPPED = Path.of("../config/workflows");

    private static final String VALID = """
            workflow: simple
            version: 1.0.0
            stages:
              - id: implement
                agent: coder
              - id: test
                agent: tester
                rework:
                  stage: implement
                  max-rounds: 3
            """;

    @TempDir
    Path directory;

    @Test
    void writesEveryShippedFileSoThatReadingItGivesTheSame() throws Exception {
        var shipped = WorkflowFiles.read(SHIPPED);
        assertThat(shipped).isNotEmpty();
        for (var file : shipped) {
            var definition = definition(file);
            var text = new WorkflowFileText().write(definition, file.description());
            var target = Files.createDirectory(directory.resolve(file.file() + ".d"));
            Files.writeString(target.resolve(file.file()), text);

            var again = WorkflowFiles.read(target).getFirst();

            assertThat(definition(again)).as(file.file()).isEqualTo(definition);
            assertThat(again.description()).as(file.file()).isEqualTo(file.description());
        }
    }

    private static WorkflowDefinition definition(DeclaredWorkflow declared) {
        return new WorkflowDefinition(
                new WorkflowRef(declared.name(), declared.version()),
                declared.stages(),
                declared.result() == null ? WorkflowResult.CHANGE : WorkflowResult.of(declared.result()).orElseThrow(),
                declared.feedbackTo(),
                declared.iterations(),
                declared.release());
    }

    /** So that the file and what work from before the upgrade follows are the same. */
    @Test
    void theShippedFileEqualsWhatTheSchemaStartsWith() throws Exception {
        var shipped = WorkflowFiles.read(SHIPPED);

        try (var postgres = new PostgreSQLContainer("postgres:17-alpine")) {
            postgres.start();
            Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .schemas("project_workflow")
                    .locations("classpath:db/migration/project_workflow")
                    .load()
                    .migrate();
            var stored = new ArrayList<Stage>();
            try (var connection = DriverManager.getConnection(
                            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                    var statement = connection.createStatement();
                    var rows = statement.executeQuery("""
                            select stage_id, agent_role, rework_stage, rework_max_rounds
                            from project_workflow.workflow_stage
                            where workflow_name = 'simple' and workflow_version = '1.0.0' order by position""")) {
                while (rows.next()) {
                    var target = rows.getString(3);
                    stored.add(new Stage(
                            rows.getString(1),
                            rows.getString(2),
                            target == null ? null : new Rework(target, rows.getInt(4))));
                }
            }

            // Later versions are files of their own; the one that the schema starts with never changes.
            assertThat(shipped)
                    .contains(new DeclaredWorkflow(
                            "simple-1.0.0.yaml", "simple", "1.0.0", stored, null, null, new WorkflowDescription(
                                    "Simple without a gate",
                                    "For work that started before gates. Only the policy asks people. Prefer a higher "
                                            + "version.")))
                    .extracting(d -> d.name() + "@" + d.version())
                    .containsExactly("diagnosis@1.0.0", "incident@1.0.0", "planned@1.0.0", "regulated@1.0.0", "review@1.0.0", "simple@1.0.0", "simple@1.1.0",
                            "simple@1.2.0", "simple@2.0.0", "standard@1.0.0", "standard@1.1.0", "standard@1.2.0",
                            "tests@1.0.0");
        }
    }

    @Test
    void readsOnlyYamlFiles() throws IOException {
        Files.writeString(directory.resolve("a.yaml"), VALID);
        Files.writeString(directory.resolve("notes.txt"), "not a workflow");

        assertThat(WorkflowFiles.read(directory))
                .extracting(DeclaredWorkflow::file, d -> new WorkflowRef(d.name(), d.version()))
                .containsExactly(org.assertj.core.api.Assertions.tuple("a.yaml", new WorkflowRef("simple", "1.0.0")));
    }

    @Test
    void refusesAnUnknownKey() {
        assertRefused(VALID + "extends: base\n", "a.yaml: unknown setting 'extends'");
        assertRefused(
                VALID.replace("max-rounds: 3", "max-rounds: 3\n      from: implement"),
                "a.yaml: Stage 'test': 'rework': unknown setting 'from'");
    }

    @Test
    void readsHowManyTasksRunAtTheSameTime() throws IOException {
        var tasks = "    agent: coder\n    tasks:\n      max-parallel: ";
        Files.writeString(directory.resolve("a.yaml"), VALID.replace("    agent: coder\n", tasks + "2\n"));

        assertThat(WorkflowFiles.read(directory).getFirst().stages().getFirst().tasks()).isEqualTo(new Tasks(2));
        assertRefused(
                VALID.replace("    agent: coder\n", tasks + "many\n"),
                "a.yaml: Stage 'implement': 'max-parallel' must be a whole number");
        assertRefused(
                VALID.replace("    agent: coder\n", tasks + "2\n      from: plan\n"),
                "a.yaml: Stage 'implement': 'tasks': unknown setting 'from'");
    }

    /** What happens to the combined change is what happens to any other. */
    @Test
    void theShippedWorkflowWithAPlanDiffersFromSimpleOnlyInThePlanAndItsTasks() throws IOException {
        var shipped = WorkflowFiles.read(Path.of("../config/workflows"));
        var planned = shipped.stream().filter(d -> d.file().equals("planned-1.0.0.yaml")).findFirst().orElseThrow();
        var simple = shipped.stream().filter(d -> d.file().equals("simple-2.0.0.yaml")).findFirst().orElseThrow();

        var stages = new ArrayList<>(planned.stages());
        assertThat(stages.remove(1)).isEqualTo(new Stage("plan", "planner"));
        assertThat(stages.get(1)).isEqualTo(new Stage("implement", "coder", null, null, null, new Tasks(3)));
        stages.set(1, new Stage("implement", "coder"));
        assertThat(stages).isEqualTo(simple.stages());
        assertThat(planned.feedbackTo()).isEqualTo("implement");
        assertThat(planned.description().title()).isEqualTo("Planned");
    }

    @Test
    void readsWhoGovernsIterations() throws IOException {
        Files.writeString(directory.resolve("a.yaml"), VALID);
        Files.writeString(directory.resolve("b.yaml"), VALID + "iterations: {}\n");
        Files.writeString(directory.resolve("c.yaml"), VALID + """
                iterations:
                  required: true
                  scope-approvers: [sponsor, product-owner]
                """);
        Files.writeString(directory.resolve("d.yaml"), VALID + """
                iterations:
                  scope-approvers: [product-owner]
                  change-approvers: []
                """);

        assertThat(WorkflowFiles.read(directory)).extracting(DeclaredWorkflow::iterations).containsExactly(
                null,
                new IterationRules(false, List.of(), List.of()),
                new IterationRules(
                        true, List.of("product-owner", "sponsor"), List.of("product-owner", "sponsor")),
                new IterationRules(false, List.of("product-owner"), List.of()));
        assertRefused(VALID + "iterations: { need: true }\n", "a.yaml: 'iterations': unknown setting 'need'");
        assertRefused(VALID + "iterations: { required: 1 }\n", "a.yaml: 'iterations': 'required' must be true or false");
        assertRefused(
                VALID + "iterations: { scope-approvers: owner }\n",
                "a.yaml: 'iterations': 'scope-approvers' must be a list");
    }

    @Test
    void theStandardWorkflowWithAProductOwnerHasTheStagesOfTheOneBefore() throws IOException {
        var shipped = WorkflowFiles.read(SHIPPED);
        var before = shipped.stream().filter(d -> d.file().equals("standard-1.0.0.yaml")).findFirst().orElseThrow();
        var standard = shipped.stream().filter(d -> d.file().equals("standard-1.1.0.yaml")).findFirst().orElseThrow();

        assertThat(standard.stages()).isEqualTo(before.stages());
        assertThat(standard.feedbackTo()).isEqualTo(before.feedbackTo());
        assertThat(before.iterations()).isNull();
        assertThat(standard.iterations())
                .isEqualTo(new IterationRules(false, List.of("product-owner"), List.of("product-owner")));
    }

    @Test
    void readsTheResult() throws IOException {
        Files.writeString(directory.resolve("a.yaml"), VALID);
        Files.writeString(directory.resolve("b.yaml"), VALID + "result: review\n");

        assertThat(WorkflowFiles.read(directory))
                .extracting(DeclaredWorkflow::result)
                .containsExactly(null, "review");
        assertRefused(VALID + "result: [review]\n", "a.yaml: 'result' must be a text");
    }

    @Test
    void readsTheStageOfFeedback() throws IOException {
        Files.writeString(directory.resolve("a.yaml"), VALID);
        Files.writeString(directory.resolve("b.yaml"), VALID + "feedback-to: implement\n");

        assertThat(WorkflowFiles.read(directory))
                .extracting(DeclaredWorkflow::feedbackTo)
                .containsExactly(null, "implement");
        assertRefused(VALID + "feedback-to: [implement]\n", "a.yaml: 'feedback-to' must be a text");
    }

    private static final String GATED = VALID + """
                gate:
                  return-to: implement
                  approvers:
                    code-owner: 2
                    security: 3
            """;

    @Test
    void readsAGate() throws IOException {
        Files.writeString(directory.resolve("a.yaml"), GATED);

        assertThat(WorkflowFiles.read(directory).getFirst().stages().getLast().gate())
                .isEqualTo(new Gate("implement", Map.of("code-owner", new RiskTier(2), "security", new RiskTier(3))));
    }

    @Test
    void refusesAMalformedGate() {
        assertRefused(
                VALID.replace("agent: coder", "agent: coder\n    gate: human"),
                "a.yaml: Stage 'implement': 'gate' must be a list of keys and values");
        assertRefused(
                GATED.replace("return-to: implement", "return-to: implement\n      separate-duties: false"),
                "a.yaml: Stage 'test': 'gate': unknown setting 'separate-duties'");
        assertRefused(GATED.replace("      return-to: implement\n", ""), "'return-to' is missing");
        assertRefused(GATED.replace("security: 3", "security: 4"), "'security' needs a tier from 0 to 3");
        assertRefused(GATED.replace("security: 3", "security: high"), "'security' needs a tier from 0 to 3");
        assertRefused(
                GATED.replace("approvers:\n        code-owner: 2\n        security: 3", "approvers: [code-owner]"),
                "'approvers' must be a list of keys and values");
    }

    @Test
    void readsWhichApprovalsAreSigned() throws IOException {
        Files.writeString(directory.resolve("a.yaml"), GATED);
        Files.writeString(directory.resolve("b.yaml"), GATED.replace(
                "return-to: implement", "return-to: implement\n      signature: true"));
        Files.writeString(directory.resolve("c.yaml"), VALID + """
                iterations:
                  scope-approvers: [product-owner]
                  signature: true
                """);

        var read = WorkflowFiles.read(directory);

        assertThat(read.get(0).stages().getLast().gate().signature()).isFalse();
        assertThat(read.get(1).stages().getLast().gate().signature()).isTrue();
        assertThat(read.get(2).iterations().signature()).isTrue();
        var text = new WorkflowFileText().write(definition(read.get(1)), null);
        assertThat(text).contains("signature: true");
        assertThat(new WorkflowFileText().write(definition(read.get(0)), null)).doesNotContain("signature");
        assertRefused(
                GATED.replace("return-to: implement", "return-to: implement\n      signature: yes please"),
                "a.yaml: Stage 'test': 'gate': 'signature' must be true or false");
        assertRefused(
                VALID + "iterations: { signature: 1 }\n",
                "a.yaml: 'iterations': 'signature' must be true or false");
    }

    /** Starts with the gate of a specification, without which nothing can be released. */
    private static final String SPECIFIED = """
            workflow: signed
            version: 1.0.0
            stages:
              - id: specify
                agent: analyst
                gate:
                  return-to: specify
                  approvers:
                    requester: 0
              - id: implement
                agent: coder
            """;

    @Test
    void readsWhoSignsOffReleases() throws IOException {
        Files.writeString(directory.resolve("a.yaml"), SPECIFIED + """
                release:
                  approvers: [release-manager, qa-lead]
                  signature: true
                  audit-pack: true
                """);
        Files.writeString(directory.resolve("b.yaml"), SPECIFIED + "release:\n  approvers: [release-manager]\n");
        Files.writeString(directory.resolve("c.yaml"), SPECIFIED);

        var read = WorkflowFiles.read(directory);

        assertThat(definition(read.get(0)).release())
                .isEqualTo(new ReleaseRules(List.of("qa-lead", "release-manager"), true, true));
        assertThat(read.get(1).release()).isEqualTo(new ReleaseRules(List.of("release-manager"), false, false));
        assertThat(read.get(2).release()).isNull();
        var text = new WorkflowFileText().write(definition(read.get(0)), null);
        assertThat(text).contains("release:", "signature: true", "audit-pack: true");
        Files.writeString(directory.resolve("d.yaml"), text);
        assertThat(definition(WorkflowFiles.read(directory).get(3))).isEqualTo(definition(read.get(0)));
        assertThat(new WorkflowFileText().write(definition(read.get(2)), null)).doesNotContain("release");
    }

    @Test
    void refusesReleaseRulesThatCannotWork() throws IOException {
        assertRefused(SPECIFIED + "release: { approvers: [qa-lead], audit: true }\n", "a.yaml: 'release'");
        assertRefused(SPECIFIED + "release: { signature: true }\n", "a.yaml: 'release'");
        assertRefused(
                SPECIFIED + "release: { approvers: [qa-lead], audit-pack: yes please }\n",
                "a.yaml: 'release': 'audit-pack' must be true or false");
        assertDefinitionRefused(SPECIFIED + "release: { approvers: [] }\n", "'release': 'approvers' needs at least one");
        assertDefinitionRefused(
                SPECIFIED + "release: { approvers: [requester] }\n", "'release': 'approvers' cannot name 'requester'");
        assertDefinitionRefused(
                VALID + "release: { approvers: [qa-lead] }\n", "'release' needs a stage that writes a specification");
        assertDefinitionRefused(
                SPECIFIED.replace("version: 1.0.0", "version: 1.0.0\nresult: review")
                        + "release: { approvers: [qa-lead] }\n",
                "a workflow that results in a review");
    }

    private void assertDefinitionRefused(String content, String message) throws IOException {
        Files.writeString(directory.resolve("a.yaml"), content);
        var declared = WorkflowFiles.read(directory).getFirst();
        assertThatThrownBy(() -> definition(declared))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(message);
    }

    private static final String CHECKED = VALID + """
                exit:
                  checks: [secrets, tests]
                  fail-on: high
                  min-coverage: 80
            """;

    @Test
    void readsExitCriteria() throws IOException {
        Files.writeString(directory.resolve("a.yaml"), CHECKED);

        assertThat(WorkflowFiles.read(directory).getFirst().stages().getLast().exit())
                .isEqualTo(new Exit(List.of("secrets", "tests"), "high", 80));
    }

    @Test
    void readsTheChecksOfWorkForTests() throws IOException {
        Files.writeString(directory.resolve("a.yaml"), CHECKED.replace("[secrets, tests]", "[test-only, coverage-gain]"));

        var file = WorkflowFiles.read(directory).getFirst();

        assertThat(file.stages().getLast().exit().checks()).containsExactly("coverage-gain", "test-only");
        new WorkflowDefinition(new WorkflowRef("simple", "1.0.0"), file.stages(), WorkflowResult.CHANGE);
    }

    @Test
    void refusesMalformedExitCriteria() {
        assertRefused(CHECKED.replace("fail-on: high", "fail-at: high"), "a.yaml: Stage 'test': 'exit': unknown setting 'fail-at'");
        assertRefused(CHECKED.replace("      fail-on: high\n", ""), "a.yaml: Stage 'test': 'exit': 'fail-on' is missing");
        assertRefused(CHECKED.replace("min-coverage: 80", "min-coverage: most"), "a.yaml: Stage 'test': 'min-coverage' must be a whole number");
        assertRefused(CHECKED.replace("[secrets, tests]", "secrets"), "a.yaml: Stage 'test': 'checks' must be a list");
        assertRefused(CHECKED.replace("[secrets, tests]", "[1]"), "a.yaml: Stage 'test': a check must be a text");
    }

    @Test
    void refusesAMissingKey() {
        assertRefused(VALID.replace("version: 1.0.0\n", ""), "a.yaml: 'version' is missing");
        assertRefused(VALID.replace("    agent: coder\n", ""), "a.yaml: Stage 'implement': 'agent' is missing");
        assertRefused(VALID.replace("- id: implement\n    agent", "- agent"), "a.yaml: Stage 1: 'id' is missing");
        assertRefused(
                VALID.replace("      max-rounds: 3\n", ""),
                "a.yaml: Stage 'test': 'rework': 'max-rounds' is missing");
    }

    @Test
    void refusesAWrongType() {
        assertRefused(VALID.replace("version: 1.0.0", "version: 1.0"), "a.yaml: 'version' must be a text");
        assertRefused(
                VALID.replace("max-rounds: 3", "max-rounds: three"),
                "a.yaml: Stage 'test': 'max-rounds' must be a whole number");
        assertRefused(VALID.replace("agent: coder", "agent: [coder]"), "Stage 'implement': 'agent' must be a text");
        assertRefused("workflow: simple\nversion: 1.0.0\nstages: none\n", "a.yaml: 'stages' must be a list");
        assertRefused(
                "workflow: simple\nversion: 1.0.0\nstages:\n  - implement\n",
                "a.yaml: Stage 1: the stage must be a list of keys and values");
    }

    @Test
    void refusesAnEmptyOrBrokenFile() {
        assertRefused("", "a.yaml: the file must be a list of keys and values");
        assertRefused("# nothing\n", "a.yaml: the file must be a list of keys and values");
        assertRefused("workflow: [", "a.yaml: ");
        assertRefused(VALID + "version: 2.0.0\n", "a.yaml: ");
    }

    private void assertRefused(String content, String message) {
        assertThatThrownBy(() -> {
                    Files.writeString(directory.resolve("a.yaml"), content);
                    WorkflowFiles.read(directory);
                })
                .isInstanceOf(InvalidWorkflowException.class)
                .hasMessageContaining(message);
    }
}
