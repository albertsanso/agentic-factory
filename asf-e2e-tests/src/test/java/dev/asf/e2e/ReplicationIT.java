package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Two control planes behind one address, one of which is killed and does not come back. */
class ReplicationIT {

    private static final int INTENTS = 5;

    @TempDir
    Path directory;

    /** So that the test does not wait for two minutes, and still far longer than a transition takes. */
    private Factory factory(FakeClaude claude) {
        return new Factory(
                        claude.url(),
                        directory,
                        Factory::writeReadme,
                        "test-key",
                        Map.of(Service.CONTROL_PLANE, Map.of(
                                "ASF_TRANSITIONS_ABANDONED_AFTER", "10s",
                                "ASF_TRANSITIONS_SWEEP_INTERVAL", "2s")))
                .controlPlanes(2);
    }

    /** The lost one leaves at least one workflow open, in the middle of a step, which the other one finishes. */
    @Test
    void workGoesOnAfterOneOfTwoControlPlanesIsLostInTheMiddleOfATransition() throws Exception {
        var answers = new CompletableFuture<Void>();
        try (var claude = new FakeClaude();
                var factory = factory(claude)) {
            claude.gate = _ -> answers;
            factory.start();
            var http = factory.api();
            var items = new ArrayList<String>();
            for (int i = 0; i < INTENTS; i++) {
                items.add(submit(http, "demo", "Documentation intent: explain the greeting"));
            }
            await().atMost(Duration.ofSeconds(60))
                    .until(() -> query(factory, "select id::text from agent_execution.run where status = 'RUNNING'")
                                    .size()
                            > 1);

            int lost;
            try (var connection = factory.database();
                    var statement = connection.createStatement()) {
                connection.setAutoCommit(false);
                // Every transition stops before its first change of a work item.
                statement.execute("lock table work_management.work_item in share mode");
                answers.complete(null);
                var executor = await().atMost(Duration.ofSeconds(60))
                        .until(
                                () -> query(factory, """
                                        select executor_id from dbos.workflow_status where status = 'PENDING'
                                        and exists (select 1 from pg_locks where not granted
                                            and relation = 'work_management.work_item'::regclass)"""),
                                open -> !open.isEmpty())
                        .getFirst();
                lost = executor.equals(Factory.executor(0)) ? 0 : 1;
                assertThat(executor).isEqualTo(Factory.executor(lost));
                factory.kill(Service.CONTROL_PLANE, lost);
                connection.rollback();
            }

            await().atMost(Duration.ofMinutes(3))
                    .pollInterval(Duration.ofSeconds(1))
                    .until(() -> items.stream().allMatch(item -> status(http, item).equals("DONE")));

            assertThat(query(factory, """
                            select work_item_id || ' ' || stage from agent_execution.run
                            group by work_item_id, stage having count(*) > 1"""))
                    .as("stages that were started twice")
                    .isEmpty();
            // Only a claim whose answer was lost costs an attempt, and then no worker began it.
            var worker = Files.readString(Path.of("target/asf-agent-worker-runtime.log"));
            for (var repeated : query(factory, "select id || ' ' || attempt from agent_execution.run where attempt > 1")) {
                var run = repeated.substring(0, repeated.indexOf(' '));
                for (int attempt = 1; attempt < Integer.parseInt(repeated.substring(run.length() + 1)); attempt++) {
                    assertThat(worker)
                            .as("an attempt that began was lost")
                            .doesNotContain("Run %s attempt %d: ".formatted(run, attempt));
                }
            }
            // The work can be done before the takeover: the lost one may have held the lease of the sweep, for a minute.
            await().atMost(Duration.ofSeconds(120))
                    .untilAsserted(() -> {
                        assertThat(query(factory, """
                                        select name || ' ' || status from dbos.workflow_status
                                        where status <> 'SUCCESS'"""))
                                .as("workflows that did not end")
                                .isEmpty();
                        assertThat(query(factory, "select type from platform.outbox where published_at is null"))
                                .as("undelivered events")
                                .isEmpty();
                    });
            // One that nobody would have finished without the takeover.
            assertThat(query(factory, """
                            select workflow_uuid from dbos.workflow_status
                            where attributes ->> 'takeovers' is not null"""))
                    .isNotEmpty();
            assertThat(factory.isAlive(Service.CONTROL_PLANE, lost)).isFalse();
        } finally {
            answers.complete(null);
        }
    }

    @Test
    void oneOfTwoControlPlanesPollsAndTheOtherOneTakesOverWhenItIsLost() throws Exception {
        var logged = List.of(length(0), length(1));
        try (var claude = new FakeClaude();
                var factory = factory(claude)) {
            factory.start();
            var http = factory.api();
            var item = submit(http, "pr", "Documentation intent: explain the greeting, as a pull request");
            await().atMost(Duration.ofSeconds(90)).until(() -> status(http, item).equals("IN_REVIEW"));
            var number = http.get()
                    .uri("/work-items/{id}/pull-request", item)
                    .retrieve()
                    .body(JsonNode.class)
                    .path("number")
                    .asInt();

            // An interval of 3 seconds. Two that poll would make twice as many requests.
            var before = looks(factory, number);
            Thread.sleep(15_000);
            assertThat(looks(factory, number) - before).isBetween(3L, 6L);

            var polling = polls(0, logged) ? 0 : 1;
            assertThat(polls(1 - polling, logged)).as("both poll").isFalse();
            factory.kill(Service.CONTROL_PLANE, polling);
            factory.github().writer("acme/pr", "reviewer-gh");
            factory.github().review(
                    "acme/pr", number, "reviewer-gh", "CHANGES_REQUESTED", "Please say more.",
                    new FakeGitHub.Comment("README.md", 1, "Too short"));

            // After the lease of a minute.
            await().atMost(Duration.ofSeconds(120))
                    .pollInterval(Duration.ofSeconds(1))
                    .until(() -> http.get()
                                    .uri("/work-items/{id}/pull-request", item)
                                    .retrieve()
                                    .body(JsonNode.class)
                                    .path("feedback")
                                    .size()
                            == 1);
            await().atMost(Duration.ofSeconds(60))
                    .until(() -> query(factory, "select id::text from agent_execution.run where stage = 'implement'")
                                    .size()
                            == 2);
            assertThat(polls(1 - polling, logged)).isTrue();
        }
    }

    /** How often the pull request itself was asked for. */
    private static long looks(Factory factory, int number) {
        return factory.github().requests.stream()
                .filter(request -> request.method().equals("GET")
                        && request.path().equals("/repos/acme/pr/pulls/" + number))
                .count();
    }

    private static int length(int controlPlane) throws Exception {
        var log = Factory.controlPlaneLog(controlPlane);
        return Files.exists(log) ? (int) Files.size(log) : 0;
    }

    /** Whether the control plane said since then that it polls. */
    private static boolean polls(int controlPlane, List<Integer> since) throws Exception {
        var bytes = Files.readAllBytes(Factory.controlPlaneLog(controlPlane));
        int from = since.get(controlPlane);
        return new String(bytes, from, bytes.length - from, StandardCharsets.UTF_8)
                .contains("looks at the open pull requests from now on");
    }

    private static String submit(RestClient http, String repository, String text) {
        return http.post()
                .uri("/intents")
                .body(Map.of("repository", repository, "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static String status(RestClient http, String item) {
        return http.get()
                .uri("/work-items/{id}", item)
                .retrieve()
                .body(JsonNode.class)
                .path("status")
                .asString();
    }

    private static List<String> query(Factory factory, String sql) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.createStatement();
                var result = statement.executeQuery(sql)) {
            var rows = new ArrayList<String>();
            while (result.next()) {
                rows.add(result.getString(1));
            }
            return rows;
        }
    }
}
