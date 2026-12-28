package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.HttpClientErrorException;
import tools.jackson.databind.JsonNode;

/** Iterations of a project from the proposal of an agent to their reports. Claude and GitHub are fake. */
class IterationsIT {

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path directory;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), directory, Factory::writeReadme, "test-key", Map.of(
                Service.CONTROL_PLANE, Map.of("ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString())));
        factory.start();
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

    private static Planned iterating(String key, String repository) {
        factory.api().post().uri("/projects").body(Planned.iterating(key, List.of(repository))).retrieve().toBodilessEntity();
        return new Planned(factory, key);
    }

    private static Map<String, Object> story(String repository, String title, int priority, String... criteria) {
        var story = new HashMap<>(Planned.story(title, criteria));
        story.put("repository", repository);
        story.put("priority", priority);
        return story;
    }

    @Test
    void anIterationIsPlannedDeliveredInPartChangedAndCarriedOver() throws Exception {
        var shop = iterating("shop", "pr");
        var first = shop.write(story("pr", "Pull request intent: the first note", 1, "AC-1"));
        var second = shop.write(story("pr", "Pull request intent: the second note", 2, "AC-1", "AC-2"));

        var number = shop.post(shop.owner, "/iterations", Map.of("goal", "People find their notes")).path("number").asInt();
        shop.commit(number, Map.of(first, 1, second, 1));
        assertThatThrownBy(() -> shop.act(shop.owner, number, "start", Map.of()))
                .isInstanceOf(HttpClientErrorException.Conflict.class)
                .hasMessageContaining("not approved");
        assertThat(shop.get("/requirements/" + first).path("work")).as("no work before the approval").isEmpty();
        shop.approveAndStart(number);

        // The first is delivered, and the second waits for its owner to approve the specification.
        shop.merge(shop.awaitWork(first, "S1"));
        var dropped = shop.awaitWork(second, "S1");
        shop.post(shop.owner, "/requirements/" + second + "/versions", Map.of(
                "basedOn", 1,
                "title", "Pull request intent: the second note",
                "description", "In two languages",
                "repository", "pr",
                "criteria", List.of(
                        Map.of("id", "AC-1", "text", "The note is in two languages"),
                        Map.of("id", "AC-2", "text", "The note says AC-2"))));
        assertThat(shop.iteration(number).path("commitments").get(1).path("version").asInt())
                .as("the old version applies until the change is approved")
                .isEqualTo(1);
        var change = new HashMap<String, Object>(Map.of(
                "requirement", second,
                "version", 2,
                "work", List.of(Map.of("workItem", dropped, "cancel", true))));
        var impact = shop.act(shop.owner, number, "impact", change);
        assertThat(impact.path("added")).hasSize(1);
        change.put("digest", impact.path("digest").asString());
        var submitted = shop.act(shop.owner, number, "changes", change).path("changes").get(0);
        assertThat(shop.item(dropped).path("status").asString()).isNotEqualTo("CANCELLED");
        shop.approve(number, "changes/" + submitted.path("id").asInt() + "/approve", submitted.path("digest").asString());
        await().atMost(Duration.ofSeconds(30)).until(() -> shop.item(dropped).path("status").asString().equals("CANCELLED"));
        var added = shop.awaitWork(second, "S1");
        assertThat(added).isNotEqualTo(dropped);

        var ended = shop.act(shop.owner, number, "end", Map.of());
        assertThat(ended.path("status").asString()).isEqualTo("IN_REVIEW");
        var report = ended.path("report");
        assertThat(report.path("delivered")).extracting(one -> one.path("requirement").asInt()).containsExactly(first);
        assertThat(report.path("open")).singleElement().satisfies(open -> {
            assertThat(open.path("requirement").asInt()).isEqualTo(second);
            assertThat(open.path("live")).extracting((JsonNode live) -> live.path("id").asString()).containsExactly(added);
        });
        assertThat(report.path("criteria").asInt()).isEqualTo(3);
        assertThat(report.path("covered").asInt()).isEqualTo(1);
        assertThat(report.path("actual").path("usd").asDouble()).isPositive();
        shop.act(shop.owner, number, "close", Map.of(
                "decisions", List.of(Map.of("requirement", second, "decision", "carry-over"))));

        // What is carried over opened the next plan.
        var next = number + 1;
        assertThat(shop.iteration(next).path("commitments")).singleElement().satisfies(carried -> {
            assertThat(carried.path("requirement").path("number").asInt()).isEqualTo(second);
            assertThat(carried.path("carriedOver").asBoolean()).isTrue();
            assertThat(carried.path("left").asInt()).isEqualTo(1);
        });
        shop.approveAndStart(next);
        assertThat(shop.work(second, "S1")).as("the work that ran goes on").isEqualTo(added);
        shop.merge(added);
        assertThat(shop.awaitRequirement(second, "DELIVERED").path("work")).hasSize(2);
        assertThat(shop.act(shop.owner, next, "end", Map.of()).path("report").path("open")).isEmpty();
        assertThat(shop.act(shop.owner, next, "close", Map.of("decisions", List.of())).path("status").asString())
                .isEqualTo("CLOSED");
        assertThat(shop.iteration(number).path("report").path("covered").asInt())
                .as("the report of the first stays as it was").isEqualTo(1);
    }

    @Test
    void anAgentPlansWithoutASandboxAndAgainAfterAPersonRemovedARequirement() throws Exception {
        var notes = iterating("notes", "demo");
        var small = notes.write(story("demo", "The first note", 1, "AC-1"));
        var large = notes.write(story("demo", "The second note", 2, "AC-1", "AC-2"));
        var other = notes.write(story("demo", "Off goal: colours", 3, "AC-1"));
        var number = notes.post(notes.owner, "/iterations", Map.of("goal", "People find their notes")).path("number").asInt();

        // The answer is held back until everything that a run could open would be there.
        var asked = new CompletableFuture<Void>();
        var answer = new CompletableFuture<Void>();
        claude.gate = request -> {
            if (request.path("system").asString().contains("You are the Iteration Planner agent")) {
                assertThat(request.path("tools")).isEmpty();
                asked.complete(null);
                return answer;
            }
            return CompletableFuture.completedFuture(null);
        };
        var before = factory.sandboxes("-a");
        try {
            var running = notes.act(notes.owner, number, "proposals", Map.of());
            assertThat(running.path("proposal").path("status").asString()).isEqualTo("RUNNING");
            asked.get(60, TimeUnit.SECONDS);
            assertThat(factory.sandboxes("-a")).isEqualTo(before);
        } finally {
            answer.complete(null);
            claude.gate = _ -> CompletableFuture.completedFuture(null);
        }
        var proposed = awaitProposal(notes, number);
        assertThat(scope(proposed)).isEqualTo(Map.of(small, 1, large, 2));
        assertThat(proposed.path("proposal").path("deferred")).singleElement().satisfies(deferred -> {
            assertThat(deferred.path("requirement").asInt()).isEqualTo(other);
            assertThat(deferred.path("reason").asString()).isEqualTo("GOAL");
            assertThat(deferred.path("text").asString()).isEqualTo("Nobody asked for it");
        });
        assertThat(factory.sandboxes("-a")).isEqualTo(before);
        assertThat(notes.get("/requirements/" + large).path("work")).isEmpty();

        notes.commit(number, Map.of(large, 1));
        notes.act(notes.owner, number, "proposals", Map.of());
        var again = awaitProposal(notes, number);
        assertThat(scope(again)).isEqualTo(Map.of(large, 2));
        assertThat(again.path("removed")).singleElement().satisfies(removed -> {
            assertThat(removed.path("requirement").asInt()).isEqualTo(small);
            assertThat(removed.path("by").asString()).isEqualTo("e2e-requester");
        });
    }

    @Test
    void aVersionThatIsPublishedDuringAnIterationAppliesToTheNextOne() throws Exception {
        var notes = iterating("later", "notes");
        var first = notes.write(story("notes", "The first note", 1, "AC-1"));
        var number = notes.post(notes.owner, "/iterations", Map.of("goal", "Notes")).path("number").asInt();
        notes.commit(number, Map.of(first, 1));
        notes.approveAndStart(number);
        var work = notes.awaitWork(first, "S1");

        // standard@1.1.0 with one more rework round, for this project alone.
        notes.operator.put()
                .uri("/workflow-drafts/{name}", "standard")
                .body(standardWithAnotherRound("later"))
                .retrieve()
                .toBodilessEntity();
        var published = notes.operator.post()
                .uri("/workflow-drafts/{name}/publish", "standard")
                .body(Map.of("revision", 1, "reason", "One more round"))
                .retrieve()
                .body(JsonNode.class);
        assertThat(published.path("projects").get(0).path("waits").asBoolean()).isTrue();
        var version = published.path("version").asString();
        var waiting = notes.operator.get().uri("/projects/later").retrieve().body(JsonNode.class);
        assertThat(waiting.path("workflow").asString()).isEqualTo("standard@1.1.0");
        assertThat(waiting.path("waiting").path("workflow").asString()).isEqualTo(version);
        assertThat(notes.item(work).path("workflow").asString()).isEqualTo("standard@1.1.0");

        notes.act(notes.owner, number, "end", Map.of());
        notes.act(notes.owner, number, "close", Map.of(
                "decisions", List.of(Map.of("requirement", first, "decision", "return"))));

        await().atMost(Duration.ofSeconds(30)).until(() -> notes.operator.get()
                .uri("/projects/later")
                .retrieve()
                .body(JsonNode.class)
                .path("workflow")
                .asString()
                .equals(version));
    }

    /** A draft of {@code standard} from 1.1.0 that differs in the rounds of the Tester only. */
    private static Map<String, Object> standardWithAnotherRound(String project) {
        var checks = List.of("secrets", "code", "dependencies", "tests");
        return Map.of(
                "base", "standard@1.1.0",
                "revision", 0,
                "projects", List.of(project),
                "feedbackTo", "implement",
                "iterations", Map.of(
                        "required", false,
                        "scopeApprovers", List.of("product-owner"),
                        "changeApprovers", List.of("product-owner")),
                "stages", List.of(
                        Map.of("id", "specify", "agent", "analyst", "gate",
                                Map.of("returnTo", "specify", "approvers", Map.of("requester", 0))),
                        Map.of("id", "implement", "agent", "coder"),
                        Map.of("id", "test", "agent", "tester",
                                "rework", Map.of("stage", "implement", "maxRounds", 4),
                                "exit", Map.of("checks", checks, "failOn", "high")),
                        Map.of("id", "review", "agent", "reviewer",
                                "rework", Map.of("stage", "implement", "maxRounds", 3),
                                "exit", Map.of("failOn", "high")),
                        Map.of("id", "security", "agent", "security",
                                "rework", Map.of("stage", "implement", "maxRounds", 3),
                                "exit", Map.of("failOn", "high"),
                                "gate", Map.of("returnTo", "implement",
                                        "approvers", Map.of("code-owner", 1, "security", 2)))));
    }

    private static JsonNode awaitProposal(Planned project, int number) {
        return await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(300)).until(
                () -> project.iteration(number),
                found -> {
                    var proposal = found.path("proposal");
                    assertThat(proposal.path("status").asString()).as(proposal.toString()).isNotEqualTo("FAILED");
                    return proposal.path("status").asString().equals("APPLIED");
                });
    }

    /** How many work items each requirement of the scope still needs. */
    private static Map<Integer, Integer> scope(JsonNode iteration) {
        return iteration.path("commitments").valueStream().collect(Collectors.toMap(
                one -> one.path("requirement").path("number").asInt(), one -> one.path("left").asInt()));
    }
}
