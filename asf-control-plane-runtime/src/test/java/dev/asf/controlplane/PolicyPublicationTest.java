package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.PolicyRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts the control plane several times on one database, with other policy files each time. */
@ExtendWith(OutputCaptureExtension.class)
class PolicyPublicationTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final Path SHIPPED = Path.of("../config/policies/1.0.0");
    private static final Instant T = Instant.parse("2026-12-23T10:00:00Z");

    @TempDir
    Path directory;

    @TempDir
    static Path identities;

    private static int databases;

    /** One for each test. */
    private String url;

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

    @BeforeEach
    void database() throws Exception {
        var name = "policies" + ++databases;
        POSTGRES.execInContainer("createdb", "-U", POSTGRES.getUsername(), name);
        url = POSTGRES.getJdbcUrl().replace("/" + POSTGRES.getDatabaseName(), "/" + name);
    }

    @Test
    void theShippedVersionBecomesActiveAndTheJournalSaysThatNoPersonDidIt(CapturedOutput output) {
        try (var context = start(Path.of("../config/policies"))) {
            var policies = context.getBean(PolicyRepository.class);
            assertThat(versions(policies)).containsExactly("1.0.0", "1.1.0");
            var activation = policies.latestActivation().orElseThrow();
            assertThat(activation.version()).hasToString("1.1.0");
            assertThat(activation.actor()).isEqualTo("system");
            var entry = context.getBean(JdbcClient.class)
                    .sql("select actor, detail from governance.audit_entry where type = 'PolicyActivated'")
                    .query()
                    .singleRow();
            assertThat(entry.get("actor")).isNull();
            assertThat(entry.get("detail")).isEqualTo("{\"version\":\"1.1.0\"}");
        }
        // The users of these tests have no approver role.
        assertThat(output).contains(
                "No user has the approver role 'code-owner' that the active policy 1.1.0 requires from tier 2 on",
                "No user has the approver role 'security' that the active policy 1.1.0 requires from tier 3 on",
                "nobody can activate another policy version than 1.1.0");
    }

    @Test
    void anInstallationKeepsItsVersionActiveWhenTheOneWithClassesArrivesAndReadsBothBackEqual() throws IOException {
        copy("1.0.0");
        start(directory).close();

        try (var context = start(Path.of("../config/policies"))) {
            assertThat(versions(context.getBean(PolicyRepository.class))).containsExactly("1.0.0", "1.1.0");
            assertThat(active(context)).isEqualTo("1.0.0");
            // The previous release reads this column only, so nothing in it is about a class.
            var rows = context.getBean(JdbcClient.class)
                    .sql("select content, risk_classes from governance.policy_version order by version")
                    .query()
                    .listOfRows();
            assertThat(rows.getFirst().get("risk_classes")).isNull();
            assertThat(rows.getLast().get("risk_classes").toString()).contains("\"high\"", "of high risk");
            assertThat(rows.getLast().get("content").toString()).doesNotContain("riskClass", "of high risk");
        }
        // Published versions are compared with their files.
        start(Path.of("../config/policies")).close();
    }

    @Test
    void publishesAllNewVersionsOrNone() throws IOException {
        copy("1.0.0");
        var hole = copy("1.1.0");
        edit(hole.resolve("policy.yaml"), "\".github/**\", ", "");

        assertThatThrownBy(() -> start(directory))
                .hasStackTraceContaining(directory.toString())
                .hasStackTraceContaining("Policy 1.1.0 must have each of these protected paths in a rule of tier 3: "
                        + ".github/**");
        assertThat(ports).isZero();

        copy("1.1.0");
        edit(hole.resolve("tests.yaml"), "lines: 501\n    tier: 2", "lines: 501\n    tier: 1");
        assertThatThrownBy(() -> start(directory))
                .hasStackTraceContaining("Policy 1.1.0, example 'a large change of files that need nobody': expected "
                        + "tier 1 with approval by code-owner, but the rules give tier 2");
        assertThat(ports).isZero();
        assertThat(JdbcClient.create(dataSource())
                        .sql("select count(*) from governance.policy_version")
                        .query(Long.class)
                        .single())
                .isZero();

        copy("1.1.0");
        try (var context = start(directory)) {
            var policies = context.getBean(PolicyRepository.class);
            assertThat(versions(policies)).containsExactly("1.0.0", "1.1.0");
            assertThat(policies.active().orElseThrow().version()).hasToString("1.1.0");
        }
    }

    @Test
    void keepsWhatIsPublishedAlsoWithoutItsFolderAndRefusesOtherContent() throws IOException {
        var first = copy("1.0.0");
        start(directory).close();

        // Comments and formatting are not content, and the version is read back as it was stored.
        edit(first.resolve("policy.yaml"), "default-tier: 2", "# As agreed\ndefault-tier:   2");
        edit(first.resolve("tests.yaml"), "tests:\n", "tests: # All of them\n");
        start(directory).close();
        assertThat(ports).isEqualTo(2);

        for (var change : List.of(
                new String[] {"policy.yaml", "lines: 500", "lines: 400"},
                new String[] {"policy.yaml", "code-owner: 2", "code-owner: 1"},
                new String[] {"tests.yaml", "lines: 40\n", "lines: 41\n"})) {
            copy("1.0.0");
            edit(first.resolve(change[0]), change[1], change[2]);
            assertThatThrownBy(() -> start(directory)).hasStackTraceContaining(
                    "Policy 1.0.0 is published with other content. A change needs a new version.");
        }

        copy("1.0.0");
        copy("1.1.0");
        try (var context = start(directory)) {
            // A higher version later is published and not active.
            assertThat(versions(context.getBean(PolicyRepository.class))).containsExactly("1.0.0", "1.1.0");
            assertThat(active(context)).isEqualTo("1.0.0");
        }
        delete(directory.resolve("1.0.0"));
        delete(directory.resolve("1.1.0"));
        try (var context = start(directory)) {
            assertThat(versions(context.getBean(PolicyRepository.class))).containsExactly("1.0.0", "1.1.0");
            assertThat(active(context)).isEqualTo("1.0.0");
        }
    }

    @Test
    void withoutAnyVersionOrWithTheFileOfAnEarlierReleaseItSaysWhatToDo() {
        assertThatThrownBy(() -> start(directory))
                .hasStackTraceContaining(directory + ": There is no policy version. Each one has a folder of its own");
        assertThatThrownBy(() -> start(Path.of("../config/policies"), "--asf.risk-file=/etc/asf/risk.yaml"))
                .hasStackTraceContaining("ASF_RISK_FILE (asf.risk-file) is set to /etc/asf/risk.yaml")
                .hasStackTraceContaining("move them to a folder of")
                .hasStackTraceContaining("remove the setting");
        assertThat(ports).isZero();
    }

    @Test
    void theDatabaseKeepsVersionsAndActivationsAndAcceptsOneActivationOfTwo() throws Exception {
        copy("1.0.0");
        copy("0.9.0");
        try (var context = start(directory)) {
            var jdbc = context.getBean(JdbcClient.class);
            for (var table : List.of("policy_version", "policy_activation")) {
                for (var statement : List.of(
                        "update governance.%s set version = version",
                        "delete from governance.%s",
                        "truncate governance.%s cascade")) {
                    assertThatThrownBy(() -> jdbc.sql(statement.formatted(table)).update())
                            .hasMessageContaining("cannot be changed or deleted");
                }
            }

            var policies = context.getBean(PolicyRepository.class);
            var latest = policies.latestActivation().orElseThrow();
            Callable<Boolean> activation = () ->
                    policies.add(latest.followedBy(PolicyVersion.parse("0.9.0"), "guard", "Back", Instant.now()));
            var results = new ArrayList<Boolean>();
            try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
                for (var result : executor.invokeAll(List.of(activation, activation))) {
                    results.add(result.get());
                }
            }
            assertThat(results).containsExactlyInAnyOrder(true, false);
            assertThat(policies.activations()).extracting(PolicyActivation::sequence).containsExactly(1, 2);
            assertThat(jdbc.sql("select count(*) from governance.audit_entry where type = 'PolicyActivated'")
                            .query(Long.class)
                            .single())
                    .isEqualTo(2);
        }
    }

    @Test
    void theMostRecentAssessmentsHoldOnlyTheLatestOfEachWorkItem() {
        try (var context = start(Path.of("../config/policies"))) {
            var assessments = context.getBean(RiskAssessmentRepository.class);
            assessments.insertIfAbsent(assessment(1, 1, 10));
            assessments.insertIfAbsent(assessment(2, 1, 30));
            assessments.insertIfAbsent(assessment(3, 2, 20));
            assessments.insertIfAbsent(assessment(4, 3, 5));
            assessments.insertIfAbsent(assessment(5, 2, 15));

            assertThat(assessments.mostRecent(500))
                    .extracting(assessment -> assessment.runId().value().getLeastSignificantBits())
                    .containsExactly(2L, 3L, 4L);
            assertThat(assessments.mostRecent(2))
                    .extracting(assessment -> assessment.runId().value().getLeastSignificantBits())
                    .containsExactly(2L, 3L);
            assertThat(assessments.mostRecent(1).getFirst()).isEqualTo(assessment(2, 1, 30));
        }
    }

    private static RiskAssessment assessment(int run, int workItem, int second) {
        return new RiskAssessment(
                new RunId(new UUID(0, run)),
                new WorkItemId(new UUID(1, workItem)),
                new Risk(new RiskTier(3), List.of(), List.of()),
                PolicyVersion.parse("1.0.0"),
                "high",
                List.of("code-owner", "security"),
                T.plusSeconds(second));
    }

    private static List<String> versions(PolicyRepository policies) {
        return policies.all().stream()
                .map(policy -> policy.version().toString())
                .sorted()
                .toList();
    }

    private static String active(ConfigurableApplicationContext context) {
        return context.getBean(PolicyRepository.class).active().orElseThrow().version().toString();
    }

    private Path copy(String version) throws IOException {
        var folder = Files.createDirectories(directory.resolve(version));
        for (var file : List.of("policy.yaml", "tests.yaml")) {
            Files.writeString(folder.resolve(file), Files.readString(SHIPPED.resolve(file)));
        }
        return folder;
    }

    private static void edit(Path file, String from, String to) throws IOException {
        var content = Files.readString(file);
        assertThat(content).contains(from);
        Files.writeString(file, content.replace(from, to));
    }

    private static void delete(Path folder) throws IOException {
        Files.delete(folder.resolve("policy.yaml"));
        Files.delete(folder.resolve("tests.yaml"));
        Files.delete(folder);
    }

    private javax.sql.DataSource dataSource() {
        return new org.springframework.jdbc.datasource.DriverManagerDataSource(
                url, POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private ConfigurableApplicationContext start(Path policies, String... more) {
        ApplicationListener<WebServerInitializedEvent> listener = _ -> ports++;
        return new SpringApplicationBuilder(ControlPlaneApplication.class)
                .listeners(listener)
                .run(Stream.concat(
                                Arrays.stream(Identities.in(identities).and(
                                        "--server.port=0",
                                        "--spring.datasource.url=" + url,
                                        "--spring.datasource.username=" + POSTGRES.getUsername(),
                                        "--spring.datasource.password=" + POSTGRES.getPassword(),
                                        "--asf.workflows-dir=../config/workflows",
                                        "--asf.agents-dir=../config/agents",
                                        "--asf.artifact-types-dir=../config/artifact-types",
                                        "--asf.policies-dir=" + policies,
                                        "--asf.quality-file=../config/quality.yaml")),
                                Arrays.stream(more))
                        .toArray(String[]::new));
    }
}
