package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * The shipped {@code planned@1.0.0}: an approved specification is split into tasks, which agents carry out at the same
 * time in sandboxes of their own. Sandboxes and merges are real; Claude and GitHub are fake.
 */
class TasksIT {

    private static final String REPOSITORY = "acme/pr";

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path directory;

    private static RestClient requester;
    private static RestClient operator;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), directory, Factory::writeReadme, "test-key", Map.of(
                Service.CONTROL_PLANE,
                Map.of("ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString(), "ASF_WORKFLOW", "planned")));
        factory.start();
        requester = as(factory.requesterToken());
        operator = factory.api();
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        if (claude != null) {
            claude.close();
        }
    }

    @Test
    void independentTasksRunAtTheSameTimeAndADependentOneGetsWhatTheyDid() throws Exception {
        var text = "Greet people in three parts";
        // Neither of the first two is answered before both have asked, which they can only do side by side.
        var waiting = ConcurrentHashMap.<String>newKeySet();
        var both = new CompletableFuture<Void>();
        claude.gate = request -> {
            var task = request.path("messages").path(0).toString();
            for (var id : List.of("T1", "T2")) {
                if (task.contains(text) && task.contains("Your task: " + id + ":")) {
                    waiting.add(id);
                    if (waiting.size() == 2) {
                        both.complete(null);
                    }
                    return both;
                }
            }
            return CompletableFuture.completedFuture(null);
        };
        String item;
        try {
            item = planned("demo", text);
            await().atMost(Duration.ofSeconds(180)).until(both::isDone);
        } finally {
            claude.gate = _ -> CompletableFuture.completedFuture(null);
            both.complete(null);
        }

        toTheEnd(item, "DONE");
        assertThat(states(item)).containsOnly("DONE");
        var patch = patch(item);
        assertThat(patch)
                .contains("+from T1", "+from T2", "+from T3", "+started with T1.txt T2.txt")
                .doesNotContain(FakeClaude.PLANNER_FILE, FakeClaude.ANALYST_FILE);
        // One Coder for each task, and none for the whole; a merge asks no agent.
        assertThat(runs(item, "coder")).hasSize(3).allSatisfy(run ->
                assertThat(run.path("task").isNull()).isFalse());
        assertThat(asked("Tester", text)).isNotEmpty();
        await().atMost(Duration.ofSeconds(60)).until(() -> factory.sandboxes().isEmpty());
    }

    @Test
    void anAgentResolvesAConflictAndTheTesterGetsTheCombinedChange() {
        var text = "Conflicting plan: greet people";
        var item = planned("demo", text);

        toTheEnd(item, "DONE");

        assertThat(patch(item))
                .contains("+" + FakeClaude.RESOLVED, "+from T1", "+from T2", "+from T3")
                .doesNotContain("<<<<<<<", "was here");
        assertThat(runs(item, "coder")).hasSize(4);
        var told = asked("Coder", text).stream().filter(task -> task.contains("Resolve the conflict")).toList();
        assertThat(told).isNotEmpty().allSatisfy(task -> assertThat(task)
                .contains("- " + FakeClaude.SHARED_FILE, "Write the file of T1", "Write the file of T2"));
    }

    @Test
    void aBlockedTaskIsAnsweredAndTheOthersDoNotRunAgain() {
        var item = planned("demo", "Independent plan. Vague T2");

        var blocked = awaitStatus(item, "BLOCKED");
        assertThat(blocked.path("blockedReason").asString()).contains("Task T2", "What belongs into T2?");
        assertThat(states(item)).containsExactly("DONE", "BLOCKED", "DONE");
        assertThat(patch(item)).contains("+from T1", "+from T3").doesNotContain("+from T2");

        requester.post().uri("/work-items/{id}/answer", item).body(Map.of("answer", "Its ID"))
                .retrieve().toBodilessEntity();

        toTheEnd(item, "DONE");
        assertThat(patch(item)).contains("+from T1", "+from T2", "+from T3");
        assertThat(runs(item, "coder").stream().map(run -> run.path("task").asString()).sorted())
                .containsExactly("T1", "T2", "T2", "T3");
        assertThat(runs(item, "planner")).hasSize(1);
    }

    @Test
    void aDefectAndAFailedCheckStartOneCoderAndTheOnePullRequestHoldsEverythingFromThePlannedCommit()
            throws Exception {
        var text = "Greet people through a pull request";
        // While the Planner works, somebody pushes to the default branch.
        var planning = new CompletableFuture<Void>();
        var goOn = new CompletableFuture<Void>();
        claude.gate = request -> {
            var system = request.path("system").asString();
            var messages = request.path("messages");
            if (system.contains("You are the Planner agent") && messages.size() > 1
                    && messages.path(0).toString().contains(text)) {
                planning.complete(null);
                return goOn;
            }
            return CompletableFuture.completedFuture(null);
        };
        String item;
        String plannedOn = factory.github().branch(REPOSITORY, "main");
        try {
            claude.defectiveText = text;
            item = planned("pr", text);
            await().atMost(Duration.ofSeconds(180)).until(planning::isDone);
            factory.github().commit(REPOSITORY, "main", "other.txt", "of a person\n", "mallory");
            goOn.complete(null);
            assertThat(factory.github().branch(REPOSITORY, "main")).isNotEqualTo(plannedOn);

            await().atMost(Duration.ofSeconds(240)).until(() -> runs(item, "coder").stream()
                    .anyMatch(run -> run.path("task").isNull()));
        } finally {
            claude.defectiveText = null;
            claude.gate = _ -> CompletableFuture.completedFuture(null);
            goOn.complete(null);
        }
        toTheEnd(item, "IN_REVIEW");
        var changes = operator.get().uri("/work-items/{id}/changes", item).retrieve().toBodilessEntity();
        assertThat(changes.getHeaders().getFirst("X-Base-Commit")).isEqualTo(plannedOn);
        assertThat(patch(item)).contains("+from T1", "+from T2", "+from T3").doesNotContain("other.txt");
        assertThat(factory.github().pullRequests(REPOSITORY))
                .filteredOn(pull -> pull.head().equals("asf/" + item))
                .hasSize(1);

        var before = runs(item, "coder").size();
        factory.github().checkRun(
                REPOSITORY, factory.github().branch(REPOSITORY, "asf/" + item), "build", "failure", "1 test failed",
                "FAILED: GreetTest\n");
        await().atMost(Duration.ofSeconds(120)).pollInterval(Duration.ofSeconds(1))
                .until(() -> asked("Coder", text).stream().anyMatch(task -> task.contains("FAILED: GreetTest")));
        toTheEnd(item, "IN_REVIEW");

        var coders = runs(item, "coder");
        assertThat(coders).hasSize(before + 1);
        assertThat(coders.getLast().path("task").isNull()).isTrue();
        assertThat(coders.stream().filter(run -> !run.path("task").isNull())).hasSize(3);
        assertThat(runs(item, "planner")).hasSize(1);
        assertThat(patch(item)).contains("+from T1", "+from T2", "+from T3");
    }

    // ------------------------------------------------------------------------------------------------ helpers

    /** Submits the intent and approves its specification. */
    private static String planned(String repository, String text) {
        var item = submit(repository, text);
        assertThat(decide(requester, awaitGate(item), "approve", null)).isEqualTo(200);
        return item;
    }

    /** Waits for the status, and lets the approvers of code decide on the way. */
    private static void toTheEnd(String item, String wanted) {
        await().atMost(Duration.ofSeconds(300)).pollInterval(Duration.ofSeconds(1)).until(() -> {
            var shown = item(item);
            var status = shown.path("status").asString();
            assertThat(status).as(() -> shown.path("blockedReason").asString("")).isNotEqualTo("BLOCKED");
            if (status.equals("AWAITING_APPROVAL")) {
                var gate = gates(item).get(0);
                if (gate != null && gate.path("status").asString().equals("OPEN")) {
                    assertThat(gate.path("subject").asString()).isEqualTo("CHANGE");
                    factory.approve(item);
                }
            }
            return status.equals(wanted);
        });
    }

    private static List<String> states(String item) {
        return operator.get().uri("/work-items/{id}/tasks", item).retrieve().body(JsonNode.class).valueStream()
                .map(task -> task.path("state").asString())
                .toList();
    }

    private static List<JsonNode> runs(String item, String role) {
        return operator.get().uri("/work-items/{id}/usage", item).retrieve().body(JsonNode.class)
                .path("runs").valueStream()
                .filter(run -> run.path("agentRole").asString().equals(role))
                .toList();
    }

    private static String patch(String item) {
        return operator.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
    }

    private static RestClient as(String token) {
        return factory.client(Service.CONTROL_PLANE)
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build();
    }

    private static String submit(String repository, String text) {
        return requester.post()
                .uri("/intents")
                .body(Map.of("repository", repository, "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    /** What the agent with this name was told first, in each of its calls about the work with this text. */
    private static List<String> asked(String agent, String text) {
        return claude.requests.stream()
                .filter(request -> request.path("system").asString().contains("You are the " + agent + " agent"))
                .map(request -> request.path("messages").path(0).toString())
                .filter(task -> task.contains(text))
                .toList();
    }

    private static JsonNode gates(String item) {
        return operator.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class);
    }

    /** The open gate of the work item, which is the latest. */
    private static JsonNode awaitGate(String item) {
        return await().atMost(Duration.ofSeconds(180))
                .until(
                        () -> gates(item).get(0),
                        gate -> gate != null && gate.path("status").asString().equals("OPEN"));
    }

    private static int decide(RestClient person, JsonNode gate, String decision, String comment) {
        var body = new java.util.HashMap<String, String>();
        body.put("role", gate.path("missingRoles").get(0).asString());
        body.put("change", gate.path("change").asString());
        body.put("comment", comment);
        return person.post()
                .uri("/gates/{id}/{decision}", gate.path("id").asString(), decision)
                .body(body)
                .exchange((_, response) -> response.getStatusCode().value());
    }

    private static JsonNode item(String id) {
        return operator.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
    }

    private static JsonNode awaitStatus(String id, String status) {
        return await().atMost(Duration.ofSeconds(180))
                .until(() -> item(id), shown -> shown.path("status").asString().equals(status));
    }
}
