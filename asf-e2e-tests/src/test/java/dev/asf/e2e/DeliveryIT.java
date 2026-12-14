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
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Runs every process of the factory, with real sandboxes on a real repository. Only Claude is fake. */
class DeliveryIT {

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
        http = RestClient.create(factory.url(Service.CONTROL_PLANE));
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        claude.close();
    }

    @Test
    void agentsDeliverAnIntent() {
        var item = submit("Add a health endpoint");

        awaitStatus(item, "DONE", 60);

        var calls = callsFor("Add a health endpoint");
        assertThat(calls).hasSize(6);
        var first = calls.getFirst();
        assertThat(first.path("system").asString()).contains("You are the Coder agent");
        assertThat(first.path("output_config").path("format").path("type").asString()).isEqualTo("json_schema");
        assertThat(first.path("tools").valueStream().map(t -> t.path("name").asString()))
                .containsExactlyInAnyOrder("read_file", "write_file", "edit_file", "run_command");

        var conversation = calls.get(3).path("messages");
        assertThat(conversation.size()).isEqualTo(7);
        assertThat(conversation.path(1).path("content").path(0).path("signature").asString())
                .isEqualTo(FakeClaude.SIGNATURE);
        assertThat(conversation.path(2).toString()).contains("Done").contains("\"is_error\":false");
        assertThat(conversation.path(4).toString()).contains("old_text was not found").contains("\"is_error\":true");
        assertThat(conversation.path(6).toString()).contains("Exit code 0").contains("hello from 0").contains("A demo");

        // The Tester starts from a fresh sandbox that has the Coder's file.
        var tester = calls.getLast();
        assertThat(tester.path("system").asString()).contains("You are the Tester agent");
        assertThat(tester.path("messages").path(0).toString()).contains("report of the coder");
        assertThat(tester.path("messages").path(2).toString()).contains("hello from 0");

        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+++ b/greet.sh").contains("+echo 'hello from 0'");
    }

    @Test
    void theCoderCorrectsTheDefectsThatTheTesterFinds() throws Exception {
        var item = submit("Rework intent: print the answer");

        awaitStatus(item, "DONE", 90);

        assertThat(attempts(List.of(item))).containsExactly(1, 1, 1, 1);
        var calls = callsFor("Rework intent");
        assertThat(calls).hasSize(9);
        // The second Coder reads the test of the Tester from its own sandbox.
        var secondCoder = calls.get(5);
        assertThat(secondCoder.path("system").asString()).contains("You are the Coder agent");
        assertThat(secondCoder.path("messages").path(0).toString())
                .contains("defects_found", "answer.sh: wrong number, shown by check.sh");
        assertThat(secondCoder.path("messages").path(2).toString())
                .contains("sh answer.sh")
                .contains("\"is_error\":false");
        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+echo 42").doesNotContain("+echo 41").contains("+++ b/check.sh");
    }

    @Test
    void theToolGatewayRefusesCallersWithoutARun() {
        var status = RestClient.create(factory.url(Service.TOOL_GATEWAY))
                .post()
                .uri("/mcp")
                .header("Authorization", "Bearer guess")
                .body(Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/list"))
                .exchange((_, response) -> response.getStatusCode().value());

        assertThat(status).isEqualTo(401);
    }

    @Test
    void invalidToolCallsAreFeedbackForTheAgent() {
        var item = submit("A clumsy agent");
        awaitStatus(item, "DONE", 60);

        var calls = callsFor("A clumsy agent");
        assertThat(calls).hasSize(6);
        var messages = calls.get(2).path("messages");
        assertThat(messages.path(2).toString()).contains("\"is_error\":true").contains("new_text");
        assertThat(messages.path(4).toString()).contains("\"is_error\":true").contains("deploy");
    }

    @Test
    void anUnknownRepositoryIsRejectedAtIntake() {
        var status = http.post()
                .uri("/intents")
                .body(Map.of("requester", "e2e", "repository", "missing", "text", "Work on nothing"))
                .exchange((_, response) -> response.getStatusCode().value());

        assertThat(status).isEqualTo(400);
        assertThat(http.get().uri("/repositories").retrieve().body(String[].class)).containsExactly("demo");
        assertThat(callsFor("Work on nothing")).isEmpty();
    }

    @Test
    void aBlockedAgentBlocksTheWorkItem() {
        var item = submit("This is too vague");

        assertThat(awaitStatus(item, "BLOCKED", 30).path("blockedReason").asString())
                .isEqualTo("Stage 'implement' failed: Which service?");
    }

    @Test
    void cancellingStopsAWorkingAgent() throws Exception {
        var before = sandboxes();
        claude.slow = true;
        var item = submit("Cancel a working agent");
        await().atMost(Duration.ofSeconds(20)).until(() -> callsFor("Cancel a working agent").size() == 2);
        assertThat(sandboxes()).hasSize(before.size() + 1);

        http.post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();

        awaitSandboxes(before);
        // The worker renews its lease every second, and only then learns that the run was cancelled.
        Thread.sleep(Duration.ofSeconds(5));
        claude.slow = false;
        Thread.sleep(Duration.ofSeconds(3));
        assertThat(callsFor("Cancel a working agent")).hasSize(2);
        awaitStatus(item, "CANCELLED", 1);
        assertThat(attempts(List.of(item))).containsExactly(1);
    }

    @Test
    void anotherWorkerTakesOverWhenOneIsKilled() throws Exception {
        var before = sandboxes();
        claude.slow = true;
        var item = submit("Survive a killed worker");
        await().atMost(Duration.ofSeconds(20)).until(() -> callsFor("Survive a killed worker").size() == 2);
        assertThat(sandboxes()).hasSize(before.size() + 1);

        factory.kill(Service.WORKER);
        claude.slow = false;
        factory.start(Service.WORKER);

        awaitStatus(item, "DONE", 60);
        assertThat(callsFor("Survive a killed worker")).hasSize(8);
        awaitSandboxes(before);
    }

    @Test
    void aLostSandboxStartsANewAttempt() throws Exception {
        var before = sandboxes();
        claude.slow = true;
        var item = submit("Survive a lost sandbox");
        await().atMost(Duration.ofSeconds(20)).until(() -> callsFor("Survive a lost sandbox").size() == 2);

        var sandbox = new ArrayList<>(sandboxes());
        sandbox.removeAll(before);
        containers("rm", "--force", sandbox.getFirst());
        claude.slow = false;

        awaitStatus(item, "DONE", 60);
        assertThat(callsFor("Survive a lost sandbox")).hasSize(8);
        awaitSandboxes(before);
    }

    @Test
    void anOverloadedModelOnlyDelaysTheWork() {
        claude.overloaded = true;
        var item = submit("Wait for the model");
        await().atMost(Duration.ofSeconds(20)).until(() -> !callsFor("Wait for the model").isEmpty());
        claude.overloaded = false;

        awaitStatus(item, "DONE", 60);
    }

    @Test
    void anUnreachableToolGatewayOnlyDelaysTheWork() throws Exception {
        factory.kill(Service.TOOL_GATEWAY);
        // More than the worker performs at once (4), so that some wait in the queue.
        var items = IntStream.range(0, 6)
                .mapToObj(number -> submit("Wait for the tools " + number))
                .toList();
        // Five leases, long enough for a run that was given up to use all its attempts.
        Thread.sleep(Duration.ofSeconds(15));
        factory.start(Service.TOOL_GATEWAY);

        // A worker may still be waiting up to 30 seconds before it tries the tool gateway again.
        items.forEach(item -> awaitStatus(item, "DONE", 120));
        assertThat(attempts(items)).hasSize(2 * items.size()).containsOnly(1);
    }

    /** The attempt of every run of the work items. */
    private static List<Integer> attempts(List<String> items) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("select work_item_id::text, attempt from agent_execution.run")) {
            var attempts = new ArrayList<Integer>();
            while (rows.next()) {
                if (items.contains(rows.getString(1))) {
                    attempts.add(rows.getInt(2));
                }
            }
            return attempts;
        }
    }

    /** A run is recorded as finished before its sandbox is removed, so the removal can lag behind the status. */
    private static void awaitSandboxes(List<String> expected) {
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(sandboxes()).isEqualTo(expected));
    }

    private static List<String> sandboxes() throws Exception {
        return containers("ps", "--filter", "name=asf-", "--format", "{{.Names}}")
                .lines()
                .sorted()
                .toList();
    }

    private static String containers(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(factory.cli()));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).isZero();
        return output;
    }

    private static String submit(String text) {
        return http.post()
                .uri("/intents")
                .body(Map.of("requester", "e2e", "repository", "demo", "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static JsonNode awaitStatus(String id, String status, int seconds) {
        return await().atMost(Duration.ofSeconds(seconds))
                .until(
                        () -> http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class),
                        item -> item.path("status").asString().equals(status));
    }

    private static List<JsonNode> callsFor(String text) {
        return claude.requests.stream()
                .filter(r -> r.path("messages").toString().contains(text))
                .toList();
    }
}
