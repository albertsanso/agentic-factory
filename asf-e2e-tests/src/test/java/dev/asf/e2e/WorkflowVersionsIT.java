package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Changes the workflow files under a running factory, as an operator does: with a restart each time. */
class WorkflowVersionsIT {

    @TempDir
    Path directory;

    private RestClient http;

    @Test
    void runningWorkKeepsItsVersionAndNewWorkGetsTheHighestOne() throws Exception {
        var shipped = Files.readString(Path.of(System.getProperty("asf.root"), "config/workflows/simple-1.0.0.yaml"));
        var workflows = Files.createDirectory(directory.resolve("workflows"));
        var first = Files.writeString(workflows.resolve("simple-1.0.0.yaml"), shipped);

        try (var claude = new FakeClaude();
                var factory = new Factory(
                        claude.url(),
                        directory,
                        Factory::writeReadme,
                        "test-key",
                        Map.of(Service.CONTROL_PLANE, Map.of("ASF_WORKFLOWS_DIR", workflows.toString())))) {
            var held = new CompletableFuture<Void>();
            claude.gate = request -> request.path("messages").toString().contains("Old work")
                    ? held
                    : CompletableFuture.completedFuture(null);
            factory.start();
            http = factory.api();
            var old = submit("Old work");
            await().atMost(Duration.ofSeconds(30)).until(() -> !claude.requests.isEmpty());

            var second = Files.writeString(workflows.resolve("simple-1.1.0.yaml"), shipped
                            .replace("version: 1.0.0", "version: 1.1.0")
                            .replace("max-rounds: 3", "max-rounds: 1")
                    + "  - id: review\n    agent: tester\n");
            Files.delete(first);
            factory.restart(Service.CONTROL_PLANE);
            claude.blockedText = "Old work";
            held.complete(null);

            awaitStatus(old, "BLOCKED");
            claude.blockedText = null;
            http.post().uri("/work-items/{id}/retry", old).retrieve().toBodilessEntity();
            assertThat(awaitStatus(old, "DONE").path("workflow").asString()).isEqualTo("simple@1.0.0");
            assertThat(stages(old)).containsExactly("implement", "implement", "test");

            var added = submit("New work");
            assertThat(awaitStatus(added, "DONE").path("workflow").asString()).isEqualTo("simple@1.1.0");
            assertThat(stages(added)).containsExactly("implement", "test", "review");

            claude.defectiveText = "Faulty work";
            var faulty = submit("Faulty work");
            assertThat(awaitStatus(faulty, "BLOCKED").path("blockedReason").asString())
                    .startsWith("Stage 'test' still found defects after 1 rework rounds");

            Files.delete(second);
            Files.writeString(first, shipped);
            factory.restart(Service.CONTROL_PLANE);
            var back = submit("Work after going back");
            assertThat(awaitStatus(back, "DONE").path("workflow").asString()).isEqualTo("simple@1.0.0");
            assertThat(stages(back)).containsExactly("implement", "test");
        }
    }

    @Test
    void workThatStartedWithoutAGateEndsWithoutOne() throws Exception {
        var root = Path.of(System.getProperty("asf.root"), "config/workflows");
        var workflows = Files.createDirectory(directory.resolve("workflows"));
        Files.copy(root.resolve("simple-1.0.0.yaml"), workflows.resolve("simple-1.0.0.yaml"));

        try (var claude = new FakeClaude();
                var factory = new Factory(
                        claude.url(),
                        directory,
                        Factory::writeReadme,
                        "test-key",
                        Map.of(Service.CONTROL_PLANE, Map.of("ASF_WORKFLOWS_DIR", workflows.toString())))) {
            var held = new CompletableFuture<Void>();
            claude.gate = request -> request.path("messages").toString().contains("Old work")
                    ? held
                    : CompletableFuture.completedFuture(null);
            factory.start();
            http = factory.api();
            var old = submit("Old work");
            await().atMost(Duration.ofSeconds(30)).until(() -> !claude.requests.isEmpty());

            Files.copy(root.resolve("simple-1.1.0.yaml"), workflows.resolve("simple-1.1.0.yaml"));
            factory.restart(Service.CONTROL_PLANE);
            held.complete(null);

            assertThat(awaitStatus(old, "DONE").path("workflow").asString()).isEqualTo("simple@1.0.0");
            assertThat(http.get().uri("/work-items/{id}/gates", old).retrieve().body(JsonNode.class))
                    .isEmpty();
            var added = submit("New work");
            assertThat(awaitStatus(added, "AWAITING_APPROVAL").path("workflow").asString())
                    .isEqualTo("simple@1.1.0");
        }
    }

    /** A role that has run keeps its version, so work that started before the packs goes on without them. */
    @Test
    void workThatStartedWithTheEarlierAgentVersionsFinishesWithoutAContextPack() throws Exception {
        var shipped = Path.of(System.getProperty("asf.root"), "config");
        var workflows = Files.createDirectory(directory.resolve("workflows"));
        Files.copy(shipped.resolve("workflows/simple-1.0.0.yaml"), workflows.resolve("simple-1.0.0.yaml"));
        var agents = directory.resolve("agents");
        for (var version : List.of(
                "coder/1.0.0", "coder/1.1.0", "tester/1.0.0", "tester/1.1.0", "reviewer/1.0.0", "security/1.0.0")) {
            var folder = Files.createDirectories(agents.resolve(version));
            for (var file : List.of("agent.yaml", "prompt.md")) {
                Files.copy(shipped.resolve("agents").resolve(version).resolve(file), folder.resolve(file));
            }
        }

        try (var claude = new FakeClaude();
                var factory = new Factory(
                        claude.url(),
                        directory,
                        Factory::writeReadme,
                        "test-key",
                        Map.of(Service.CONTROL_PLANE, Map.of(
                                "ASF_WORKFLOWS_DIR", workflows.toString(),
                                "ASF_AGENTS_DIR", agents.toString())))) {
            var held = new CompletableFuture<Void>();
            // Both roles of the workflow have run once the Tester is asked.
            claude.gate = request -> request.path("system").asString().contains("You are the Tester agent")
                            && request.path("messages").toString().contains("old agents")
                    ? held
                    : CompletableFuture.completedFuture(null);
            factory.start();
            http = factory.api();
            var old = submit("Rework intent: old agents");
            await().atMost(Duration.ofSeconds(60))
                    .until(() -> claude.requests.stream().anyMatch(request ->
                            request.path("system").asString().contains("You are the Tester agent")));

            factory.restart(Service.CONTROL_PLANE, Map.of("ASF_AGENTS_DIR", shipped.resolve("agents").toString()));
            for (var role : List.of("coder", "tester")) {
                http.post()
                        .uri("/agents/{role}/releases", role)
                        .body(Map.of("version", "1.2.0", "reason", "They read context packs"))
                        .retrieve()
                        .toBodilessEntity();
            }
            held.complete(null);

            awaitStatus(old, "DONE");
            assertThat(stages(old)).containsExactly("implement", "test", "implement", "test");
            assertThat(claude.requests)
                    .noneMatch(request -> request.path("messages").toString().contains("<repository-context-"));
            assertThat(contextPacks(old)).isEmpty();

            var added = submit("Rework intent: new agents");
            awaitStatus(added, "DONE");
            assertThat(contextPacks(added)).hasSize(4);
            assertThat(claude.requests)
                    .filteredOn(request -> request.path("messages").toString().contains("new agents"))
                    .allSatisfy(request -> assertThat(request.path("messages").path(0).toString())
                            .contains("<repository-context-"));
        }
    }

    private JsonNode contextPacks(String id) {
        return http.get().uri("/work-items/{id}/context-packs", id).retrieve().body(JsonNode.class).path("attempts");
    }

    private String submit(String text) {
        return http.post()
                .uri("/intents")
                .body(Map.of("repository", "demo", "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private JsonNode awaitStatus(String id, String status) {
        return await().atMost(Duration.ofSeconds(90))
                .until(
                        () -> http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class),
                        item -> item.path("status").asString().equals(status));
    }

    /** The stage of every run of the work item, oldest first. */
    private List<String> stages(String id) {
        return http.get().uri("/work-items/{id}/usage", id).retrieve().body(JsonNode.class)
                .path("runs")
                .valueStream()
                .map(run -> run.path("stage").asString())
                .toList();
    }
}
