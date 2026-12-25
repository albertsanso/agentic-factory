package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Canaries of Coder versions over the whole factory. There is no suite, so each needs a reason. */
class CanaryIT {

    /** With this in the text, no change is ever good enough for the Tester. */
    private static final String HOPELESS = "Hopeless work";

    @TempDir
    Path directory;

    private Factory factory;
    private RestClient http;

    @Test
    void aCanaryFallsBackWhenItsWorkIsBlockedAndAGoodOneGoesOnUntilItIsReleased() throws Exception {
        var agents = agents("2.0.0", "3.0.0");
        try (var claude = new FakeClaude();
                var started = new Factory(claude.url(), Files.createDirectory(directory.resolve("factory")))) {
            claude.defectiveText = HOPELESS;
            factory = started;
            factory.start();
            // The new versions come after the first start, which released the shipped ones.
            factory.restart(Service.CONTROL_PLANE, Map.of(
                    "ASF_AGENTS_DIR", agents.toString(),
                    "ASF_CANARY_MIN_WORK_ITEMS", "2",
                    "ASF_CANARY_SWEEP_INTERVAL", "1s"));
            http = factory.api();

            fallsBack();
            goesOnUntilItIsReleased();

            // The last ones are removed shortly after the work is done.
            await().atMost(Duration.ofSeconds(60)).until(() -> factory.sandboxes().isEmpty());
        }
    }

    private void fallsBack() {
        start("3.0.0");
        var elsewhere = submit("notes", "Work of another repository");
        var inProgress = submit("demo", "Greet the first person");
        var gate = awaitGate(inProgress, null);
        assertThat(coders(inProgress)).containsExactly("3.0.0");
        assertThat(canary().path("status").asString()).isEqualTo("RUNNING");

        var hopeless = submit("demo", HOPELESS);
        awaitStatus(hopeless, "BLOCKED");
        assertThat(coders(hopeless)).hasSize(4).containsOnly("3.0.0");

        // One of two is blocked, which is more than 40%.
        var ended = await().atMost(Duration.ofSeconds(30))
                .until(this::canary, canary -> !canary.path("status").asString().equals("RUNNING"));
        assertThat(ended.path("status").asString()).isEqualTo("FELL_BACK");
        assertThat(ended.path("exceeded").asString()).isEqualTo("BLOCKED_WORK_ITEMS");
        assertThat(ended.path("figures").path("workItems").asInt()).isEqualTo(2);
        assertThat(ended.path("figures").path("blockedWorkItems").asInt()).isEqualTo(1);
        assertThat(ended.path("figures").path("failedRuns").asInt()).isZero();
        assertThat(ended.path("endedBy").isNull()).isTrue();

        var after = submit("demo", "Greet the second person");
        finish(after);
        assertThat(coders(after)).containsExactly("1.2.0");

        // The work in progress goes back to the Coder that it started with.
        factory.decide(gate, "code-owner", "request-changes", "Say goodbye as well");
        awaitGate(inProgress, gate.path("id").asString());
        finish(inProgress);
        assertThat(coders(inProgress)).containsExactly("3.0.0", "3.0.0");

        finish(elsewhere);
        assertThat(coders(elsewhere)).containsExactly("1.2.0");
    }

    private void goesOnUntilItIsReleased() {
        start("2.0.0");
        for (var text : List.of("Greet the third person", "Greet the fourth person", "Greet the fifth person")) {
            var item = submit("demo", text);
            finish(item);
            assertThat(coders(item)).containsExactly("2.0.0");
        }
        // Several sweeps with enough work items.
        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(10))
                .until(() -> canary().path("status").asString().equals("RUNNING"));
        var elsewhere = submit("notes", "More work of another repository");
        finish(elsewhere);
        assertThat(coders(elsewhere)).containsExactly("1.2.0");

        http.post()
                .uri("/agents/coder/releases")
                .body(Map.of("version", "2.0.0", "reason", "It went well"))
                .retrieve()
                .toBodilessEntity();

        assertThat(canary().path("status").asString()).isEqualTo("RELEASED");
        var released = submit("notes", "Work after the release");
        finish(released);
        assertThat(coders(released)).containsExactly("2.0.0");
    }

    private void start(String version) {
        http.post()
                .uri("/agents/coder/canaries")
                .body(Map.of(
                        "version", version, "repositories", List.of("demo"), "limitUsd", 50, "reason", "Try it"))
                .retrieve()
                .toBodilessEntity();
    }

    /** The latest one. */
    private JsonNode canary() {
        return http.get().uri("/agents/coder/canaries").retrieve().body(JsonNode.class).get(0);
    }

    private String submit(String repository, String text) {
        return http.post()
                .uri("/intents")
                .body(Map.of("repository", repository, "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private String status(String item) {
        return http.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class).path("status").asString();
    }

    private void awaitStatus(String item, String status) {
        await().atMost(Duration.ofMinutes(3)).until(() -> status(item), status::equals);
    }

    /** The open gate of the work item, other than {@code before}. */
    private JsonNode awaitGate(String item, String before) {
        return await().atMost(Duration.ofMinutes(3))
                .until(
                        () -> status(item).equals("AWAITING_APPROVAL")
                                ? http.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class).get(0)
                                : null,
                        gate -> gate != null && !gate.path("id").asString().equals(before));
    }

    /** Approves the gate that the change waits at. */
    private void finish(String item) {
        await().atMost(Duration.ofMinutes(3)).until(() -> {
            var status = status(item);
            if (status.equals("AWAITING_APPROVAL")) {
                factory.approve(item);
            }
            return status.equals("DONE");
        });
    }

    /** The version of each run of the Coder. */
    private List<String> coders(String item) {
        return http.get()
                .uri("/work-items/{id}/usage", item)
                .retrieve()
                .body(JsonNode.class)
                .path("runs")
                .valueStream()
                .filter(run -> run.path("agentRole").asString().equals("coder"))
                .map(run -> run.path("agentVersion").asString())
                .toList();
    }

    /** The shipped agents, and further Coder versions that do the same as the shipped one. */
    private Path agents(String... versions) throws IOException {
        var shipped = Path.of(System.getProperty("asf.root"), "config/agents");
        var agents = directory.resolve("agents");
        try (var files = Files.walk(shipped)) {
            for (var source : files.toList()) {
                var target = agents.resolve(shipped.relativize(source).toString());
                if (Files.isDirectory(source)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(source, target);
                }
            }
        }
        var base = agents.resolve("coder/1.2.0");
        for (var version : versions) {
            var added = Files.createDirectories(agents.resolve("coder").resolve(version));
            Files.copy(base.resolve("agent.yaml"), added.resolve("agent.yaml"));
            Files.writeString(
                    added.resolve("prompt.md"),
                    Files.readString(base.resolve("prompt.md")) + "\nThis is version " + version + ".\n");
        }
        return agents;
    }
}
