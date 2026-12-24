package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** A project whose requirements become work, as its people use it over HTTP: the requester owns, others approve. */
final class Planned {

    static final String REPOSITORY = "acme/pr";

    private final Factory factory;
    private final String path;
    final RestClient owner;
    final RestClient operator;

    Planned(Factory factory, String key) {
        this.factory = factory;
        this.path = "/projects/" + key;
        this.owner = as(factory.requesterToken());
        this.operator = factory.api();
    }

    RestClient as(String token) {
        return factory.client(Service.CONTROL_PLANE)
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build();
    }

    static Map<String, Object> project(String key, String workflow) {
        return project(key, workflow, List.of("pr"));
    }

    static Map<String, Object> project(String key, String workflow, List<String> repositories) {
        return new HashMap<>(Map.of(
                "key", key,
                "name", "Shop",
                "riskClass", "low",
                "workflow", workflow,
                "repositories", repositories,
                "members", List.of("e2e-requester", "e2e-code-owner", "e2e-security"),
                "approvers", Map.of("code-owner", List.of("e2e-code-owner"), "security", List.of("e2e-security"))));
    }

    /** One that works in iterations and asks nobody about their scope. */
    static Map<String, Object> iteratingFreely(String key, List<String> repositories) {
        var project = iterating(key, repositories);
        project.put("workflow", "simple@2.0.0");
        return project;
    }

    /** One that works in iterations, whose scope the product owner approves. */
    static Map<String, Object> iterating(String key, List<String> repositories) {
        var project = project(key, "standard@1.1.0", repositories);
        project.put("members", List.of("e2e-requester", "e2e-code-owner", "e2e-security", "e2e-product-owner"));
        project.put("approvers", Map.of(
                "code-owner", List.of("e2e-code-owner"),
                "security", List.of("e2e-security"),
                "product-owner", List.of("e2e-product-owner")));
        project.put("iterations", Map.of(
                "mode", "timeboxed",
                "weeks", 2,
                "reviewHours", 30,
                "agentBudgetUsd", 400,
                "reviewMinutesPerWorkItem", 180,
                "costPerWorkItemUsd", 40));
        return project;
    }

    static Map<String, Object> story(String title, String... criteria) {
        return Map.of("level", "story", "title", title, "repository", "pr", "priority", 1, "criteria",
                List.of(criteria).stream().map(id -> Map.of("id", id, "text", "The note says " + id)).toList());
    }

    static Map<String, Object> slice(String id, String title, List<String> criteria, String... dependsOn) {
        return Map.of("id", id, "title", title, "criteria", criteria, "dependsOn", List.of(dependsOn));
    }

    JsonNode post(RestClient person, String below, Object body) {
        return person.post().uri(path + below).body(body).retrieve().body(JsonNode.class);
    }

    JsonNode get(String below) {
        return owner.get().uri(path + below).retrieve().body(JsonNode.class);
    }

    JsonNode iteration(int number) {
        return get("/iterations/" + number);
    }

    JsonNode act(RestClient person, int iteration, String action, Object body) {
        return post(person, "/iterations/" + iteration + "/" + action, body);
    }

    /** Submits the scope, lets the product owner approve what it is then, and starts the iteration. */
    void approveAndStart(int iteration) {
        var submitted = act(owner, iteration, "submit", Map.of("revision", iteration(iteration).path("revision").asInt()));
        approve(iteration, "approve", submitted.path("approval").path("digest").asString());
        act(owner, iteration, "start", Map.of());
    }

    void approve(int iteration, String action, String digest) {
        act(as(factory.approverToken("product-owner")), iteration, action, Map.of("role", "product-owner", "digest", digest));
    }

    /** Replaces what the plan commits. */
    void commit(int iteration, Map<Integer, Integer> versions) {
        var read = iteration(iteration);
        var body = new HashMap<String, Object>(Map.of(
                "revision", read.path("revision").asInt(),
                "goal", read.path("goal").asString(),
                "weeks", read.path("weeks").asInt(),
                "capacity", read.path("capacity")));
        body.put("commitments", versions.entrySet().stream()
                .map(one -> Map.of("requirement", one.getKey(), "version", one.getValue()))
                .toList());
        owner.put().uri(path + "/iterations/" + iteration).body(body).retrieve().toBodilessEntity();
    }

    int write(Map<String, Object> requirement) {
        return post(owner, "/requirements", requirement).path("summary").path("number").asInt();
    }

    void split(int number, List<Map<String, Object>> slices) {
        owner.put().uri(path + "/requirements/" + number + "/versions/1/split")
                .body(Map.of("revision", get("/requirements/" + number).path("revision").asInt(), "slices", slices))
                .retrieve().toBodilessEntity();
    }

    /** The work item of a slice, once it exists and was not cancelled. */
    String awaitWork(int number, String slice) {
        return await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(500))
                .until(() -> work(number, slice), id -> id != null);
    }

    String work(int number, String slice) {
        return get("/requirements/" + number).path("work").valueStream()
                .filter(work -> work.path("slice").asString().equals(slice)
                        && !work.path("status").asString().equals("CANCELLED"))
                .map(work -> work.path("id").asString())
                .reduce((_, last) -> last)
                .orElse(null);
    }

    JsonNode awaitRequirement(int number, String status) {
        return await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(500)).until(
                () -> get("/requirements/" + number),
                found -> found.path("summary").path("status").asString().equals(status));
    }

    JsonNode item(String id) {
        return operator.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
    }

    /** Lets the owner approve the specification and the others the change, until the pull request is open. */
    int awaitPullRequest(String item) {
        await().atMost(Duration.ofSeconds(180)).pollInterval(Duration.ofMillis(500)).until(() -> {
            var shown = item(item);
            assertThat(shown.path("status").asString()).as(shown.path("blockedReason").asString()).isNotEqualTo("BLOCKED");
            if (shown.path("status").asString().equals("AWAITING_APPROVAL")) {
                approveOpenGate(item);
            }
            return shown.path("status").asString().equals("IN_REVIEW");
        });
        return operator.get().uri("/work-items/{id}/pull-request", item).retrieve().body(JsonNode.class)
                .path("number").asInt();
    }

    private void approveOpenGate(String item) {
        var gate = operator.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class).get(0);
        if (gate == null || !gate.path("status").asString().equals("OPEN")) {
            return;
        }
        if (!gate.path("subject").asString().equals("SPECIFICATION")) {
            factory.approve(item);
            return;
        }
        owner.post().uri("/gates/{id}/approve", gate.path("id").asString())
                .body(Map.of("role", "requester", "change", gate.path("change").asString()))
                .retrieve().toBodilessEntity();
    }

    void merge(String item) throws Exception {
        factory.github().merge(REPOSITORY, awaitPullRequest(item));
        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(500))
                .until(() -> item(item).path("status").asString().equals("DONE"));
    }
}
