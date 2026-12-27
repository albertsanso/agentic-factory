package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * The review stages and the checks of {@code simple@1.2.0} in the running factory, with a stub in place of the
 * scanners. The real image of the scanners is covered by {@code ScannerIT}.
 */
class VerificationIT {

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path repositories;

    private static RestClient http;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), repositories);
        factory.start();
        http = factory.api();
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        claude.close();
    }

    @Test
    void theCoderCorrectsAFindingOfTheReviewer() throws SQLException {
        var item = submit("demo", "Finding intent: greet", null);

        awaitDone(item);

        assertThat(roles(item))
                .containsExactly("coder", "tester", "reviewer", "coder", "tester", "reviewer", "security");
        assertThat(statuses(item)).containsExactly("PASSED", "FAILED", "PASSED", "PASSED", "PASSED");
    }

    @Test
    void whatAReviewerEditsIsNotPartOfTheChange() {
        var item = submit("demo", "Meddling intent: greet", null);

        awaitDone(item);

        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+++ b/greet.sh").doesNotContain("meddled");
        // Neither reviewing stage stored a change, so what the Tester left is byte for byte what follows.
        assertThat(changeStages(item)).containsExactlyInAnyOrder("implement", "test");
    }

    @Test
    void aCredentialOpensNoPullRequestUntilAnotherPersonAcceptsItsFinding() {
        var item = submit("pr", "Credential intent: greet", factory.leadToken());

        awaitStatus(item, "BLOCKED", 180);

        int pullRequest = http.get().uri("/work-items/{id}/pull-request", item)
                .exchange((_, response) -> response.getStatusCode().value());
        assertThat(pullRequest).isEqualTo(404);
        var verifications = http.get().uri("/work-items/{id}/verifications", item).retrieve().body(JsonNode.class);
        var finding = verifications.path(verifications.size() - 1).path("findings").path(0);
        assertThat(finding.path("check").asString()).isEqualTo("secrets");
        var fingerprint = finding.path("fingerprint").asString();

        // The requester has the role, and is refused all the same.
        assertThat(accept(item, fingerprint, factory.leadToken())).isEqualTo(403);
        assertThat(accept(item, fingerprint, factory.approverToken("security"))).isEqualTo(204);
        http.post().uri("/work-items/{id}/retry", item).retrieve().toBodilessEntity();

        var gate = await().atMost(Duration.ofSeconds(120))
                .until(
                        () -> http.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class),
                        gates -> gates.size() > 0)
                .path(0);
        assertThat(gate.path("evidence").toString()).contains("accepted by e2e-security: An example value");
    }

    @Test
    void aControlPlaneThatDiesDuringACheckRunsItAgainAndTheWorkGoesOnOnce() throws Exception {
        var item = submit("demo", "Slow intent: greet", null);
        await().atMost(Duration.ofSeconds(60)).until(() -> statuses(item).contains("RUNNING"));

        factory.kill(Service.CONTROL_PLANE);
        factory.start(Service.CONTROL_PLANE);

        awaitDone(item);
        assertThat(roles(item)).containsExactly("coder", "tester", "reviewer", "security");
        assertThat(statuses(item)).containsExactly("PASSED", "PASSED", "PASSED");
    }

    /**
     * A factory of its own, whose one repository has an application and end-to-end tests, and whose workflow asks for
     * them. The change breaks the running application: the factory finds it, the Coder gets the output and corrects it,
     * and no finding stands for the criterion, so nobody can accept it.
     */
    @Test
    void aChangeThatBreaksTheRunningApplicationReturnsToTheCoderWithTheOutput(@TempDir Path directory)
            throws Exception {
        buildDoorImage(Factory.containerCli());
        var workflows = Files.createDirectory(directory.resolve("workflows"));
        try (var shipped = Files.newDirectoryStream(Factory.shippedWorkflows(), "*.yaml")) {
            for (var file : shipped) {
                if (!file.getFileName().toString().matches("(simple-2|planned-|standard-).*")) {
                    Files.copy(file, workflows.resolve(file.getFileName()));
                }
            }
        }
        var tested = Files.readString(Factory.shippedWorkflows().resolve("simple-1.2.0.yaml"))
                .replace("version: 1.2.0", "version: 1.3.0")
                .replace("checks: [secrets, code, dependencies, tests]", "checks: [secrets, tests, end-to-end]");
        Files.writeString(workflows.resolve("simple-1.3.0.yaml"), tested);
        var repositories = directory.resolve("tested-repositories.yaml");
        Files.writeString(repositories, """
                asf.sandbox.repositories.app:
                  url: %s
                  preview:
                    start: [java, App.java]
                    port: 8080
                    ready: /health
                  end-to-end:
                    command: [sh, e2e.sh]
                """.formatted(directory.resolve("demo")));
        var settings = Map.of(
                Service.CONTROL_PLANE,
                Map.of("ASF_WORKFLOWS_DIR", workflows.toString(), "ASF_REPOSITORIES_FILE", repositories.toString()),
                Service.EXECUTION,
                Map.of(
                        "ASF_REPOSITORIES_FILE", repositories.toString(),
                        "ASF_SANDBOX_EGRESS_PROXY_IMAGE", DOOR_IMAGE));
        try (var model = new FakeClaude();
                var tests = new Factory(model.url(), directory, VerificationIT::application, "test-key", settings)) {
            tests.start();
            var api = tests.api();
            var item = api.post()
                    .uri("/intents")
                    .body(Map.of("repository", "app", "text", "Breaking intent: greet"))
                    .retrieve()
                    .body(JsonNode.class)
                    .path("id")
                    .asString();

            await().atMost(Duration.ofSeconds(600))
                    .until(
                            () -> {
                                var current = api.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class);
                                if (current.path("status").asString().equals("AWAITING_APPROVAL")) {
                                    tests.approve(item);
                                }
                                return current.path("status").asString();
                            },
                            status -> status.equals("DONE") || status.equals("BLOCKED"));

            var verifications =
                    api.get().uri("/work-items/{id}/verifications", item).retrieve().body(JsonNode.class);
            assertThat(api.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class)
                            .path("status").asString())
                    .as(verifications.toString())
                    .isEqualTo("DONE");
            var first = verifications.path(0);
            assertThat(first.path("criteria").toString()).contains("end-to-end", "tests failed with exit code 1");
            assertThat(first.path("findings").toString()).doesNotContain("end-to-end");
            assertThat(api.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class))
                    .contains("+echo 'hello'");
            await().atMost(Duration.ofSeconds(60)).until(() -> tests.sandboxes("--all").isEmpty());
        }
    }

    private static final String DOOR_IMAGE = "localhost/asf-test/egress-proxy:e2e";

    /** From the jar of this build, on the image of the sandboxes, which has a Java runtime and is there already. */
    private static void buildDoorImage(String cli) throws Exception {
        Path jar;
        try (var files = Files.list(Path.of("../asf-execution/asf-execution-egress-proxy/target"))) {
            jar = files.filter(f -> f.getFileName().toString().matches("asf-execution-egress-proxy-.*\\.jar"))
                    .findFirst()
                    .orElseThrow();
        }
        var context = Files.createTempDirectory("asf-door-image-");
        Files.copy(jar, context.resolve("app.jar"));
        Files.writeString(
                context.resolve("Containerfile"),
                "FROM docker.io/library/maven:3-eclipse-temurin-25\nCOPY app.jar /app/app.jar\n");
        var process = new ProcessBuilder(cli, "build", "--file", "Containerfile", "--tag", DOOR_IMAGE, ".")
                .directory(context.toFile())
                .redirectErrorStream(true)
                .start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(output).isZero();
    }

    /** A server that greets with what {@code greet.sh} says, and a test that calls it. */
    private static void application(Path repository) throws Exception {
        Files.writeString(repository.resolve("greet.sh"), "echo hello\n");
        Files.writeString(repository.resolve("e2e.sh"), """
                said=$(curl -sS -m 20 http://localhost:8080/greet)
                echo "greeting was: $said"
                test "$said" = hello
                """);
        Files.writeString(repository.resolve("App.java"), """
                import com.sun.net.httpserver.HttpServer;
                import java.net.InetSocketAddress;

                public class App {
                    public static void main(String[] args) throws Exception {
                        var server = HttpServer.create(new InetSocketAddress(8080), 0);
                        server.createContext("/", exchange -> {
                            try {
                                var greeting = new ProcessBuilder("sh", "greet.sh").start().getInputStream();
                                var body = greeting.readAllBytes();
                                exchange.sendResponseHeaders(200, body.length);
                                exchange.getResponseBody().write(body);
                            } finally {
                                exchange.close();
                            }
                        });
                        server.start();
                    }
                }
                """);
        Factory.writeReadme(repository);
    }

    private static int accept(String item, String fingerprint, String token) {
        return factory.client(Service.CONTROL_PLANE)
                .build()
                .post()
                .uri("/work-items/{id}/accepted-findings", item)
                .header("Authorization", "Bearer " + token)
                .body(Map.of("fingerprint", fingerprint, "reason", "An example value"))
                .exchange((_, response) -> response.getStatusCode().value());
    }

    private static String submit(String repository, String text, String token) {
        var request = http.post().uri("/intents");
        if (token != null) {
            request.headers(headers -> headers.setBearerAuth(token));
        }
        return request.body(Map.of("repository", repository, "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static void awaitDone(String id) {
        await().atMost(Duration.ofSeconds(200))
                .until(
                        () -> {
                            var item = http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
                            if (item.path("status").asString().equals("AWAITING_APPROVAL")) {
                                factory.approve(id);
                            }
                            return item;
                        },
                        item -> item.path("status").asString().equals("DONE"));
    }

    private static void awaitStatus(String id, String status, int seconds) {
        await().atMost(Duration.ofSeconds(seconds))
                .until(() -> http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class)
                        .path("status").asString().equals(status));
    }

    private static List<String> roles(String item) throws SQLException {
        return column("select agent_role from agent_execution.run where work_item_id = ?::uuid order by requested_at",
                item);
    }

    private static List<String> statuses(String item) throws SQLException {
        return column("select status from quality.verification where work_item_id = ?::uuid order by requested_at",
                item);
    }

    private static List<String> changeStages(String item) {
        try {
            return column("""
                    select stage from knowledge.artifact
                    where work_item_id = ?::uuid and type = 'change-set'""", item);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> column(String query, String item) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.prepareStatement(query)) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                var values = new ArrayList<String>();
                while (rows.next()) {
                    values.add(rows.getString(1));
                }
                return values;
            }
        }
    }
}
