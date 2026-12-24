package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * The shipped {@code simple@2.0.0}: an intent becomes a specification that its requester approves, and only then code.
 * Sandboxes are real; Claude and GitHub are fake.
 */
class SpecificationIT {

    private static final String REPOSITORY = "acme/pr";

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path directory;

    /** Who submits here, and an operator, who may do everything else. */
    private static RestClient requester;

    private static RestClient operator;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), directory, Factory::writeReadme, "test-key", Map.of(
                Service.CONTROL_PLANE, Map.of("ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString())));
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
    void anUnclearIntentIsBlockedWithItsQuestionsAndTheAnswerLeadsToASpecification() {
        var text = "Unclear intent: be nicer to people";
        var item = submit("demo", text);

        var blocked = awaitStatus(item, "BLOCKED");
        assertThat(blocked.path("blockedReason").asString())
                .contains("1. Whom do we greet? I suggest: everybody.", "2. In which language?");
        assertThat(specifications(item)).isEmpty();
        assertThat(asked("Coder", text)).isEmpty();

        requester.post().uri("/work-items/{id}/answer", item).body(Map.of("answer", "Everybody, in English"))
                .retrieve().toBodilessEntity();

        awaitGate(item);
        assertThat(specifications(item)).hasSize(1);
        assertThat(asked("Analyst", text).getLast()).contains("Whom do we greet?", "Everybody, in English");
        assertThat(asked("Coder", text)).isEmpty();
        cancel(item);
    }

    @Test
    void onlyTheRequesterApprovesAndTheCoderGetsTheApprovedVersionOnly() {
        var text = "Greet people, specified in two versions";
        var item = submit("demo", text);
        var first = awaitGate(item);
        assertThat(first.path("subject").asString()).isEqualTo("SPECIFICATION");

        // Neither an operator nor an approver of code can stand in for the requester.
        for (var token : List.of(factory.operatorToken(), factory.approverToken("code-owner"))) {
            assertThat(decide(as(token), first, "approve", null)).isEqualTo(403);
            assertThat(decide(as(token), first, "request-changes", "No")).isEqualTo(403);
        }
        assertThat(decide(requester, first, "request-changes", "Greet them by name")).isEqualTo(200);

        var second = await().atMost(Duration.ofSeconds(120))
                .until(() -> awaitGate(item), gate -> !gate.path("id").equals(first.path("id")));
        assertThat(asked("Analyst", text).getLast())
                .contains("your last version of the specification", "First draft", "Greet them by name");
        assertThat(asked("Coder", text)).isEmpty();
        assertThat(decide(requester, second, "approve", null)).isEqualTo(200);

        // The gate about the code, which needs somebody else.
        var code = await().atMost(Duration.ofSeconds(180))
                .until(() -> awaitGate(item), gate -> gate.path("subject").asString().equals("CHANGE"));
        assertThat(decide(requester, code, "approve", null)).isEqualTo(403);
        for (var agent : List.of("Coder", "Tester", "Reviewer", "Security")) {
            assertThat(asked(agent, text)).as(agent).isNotEmpty().allSatisfy(task -> assertThat(task)
                    .contains("The requester approved this specification", "Second draft", "- AC-3: ")
                    .doesNotContain("First draft"));
        }

        // What the Analyst did in its sandbox is gone.
        var patch = operator.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("greet.sh").doesNotContain(FakeClaude.ANALYST_FILE);

        var versions = specifications(item);
        assertThat(versions).hasSize(2);
        assertThat(versions.get(0).path("approvedBy").isNull()).isTrue();
        assertThat(versions.get(1).path("approvedBy").asString()).isEqualTo("e2e-requester");
        assertThat(versions.get(1).path("coverage").path("criteria").valueStream()
                        .map(c -> c.path("id").asString() + " " + c.path("state").asString()))
                .containsExactly("AC-1 COVERED", "AC-2 NOT_COVERED", "AC-3 COVERED");
        assertThat(code.path("evidence").valueStream()
                        .filter(check -> check.path("check").asString().equals("CRITERION"))
                        .map(check -> check.path("subject").asString() + " " + check.path("mark").asString()))
                .containsExactly("AC-1 PASSED", "AC-2 ATTENTION", "AC-3 PASSED");

        assertThat(factory.approve(item)).isTrue();
        awaitStatus(item, "DONE");
    }

    @Test
    void aFailedCheckStartsTheCoderAndAsksTheRequesterNothingAgain() throws Exception {
        var text = "Pull request intent: add a note, as specified";
        var item = submit("pr", text);
        assertThat(decide(requester, awaitGate(item), "approve", null)).isEqualTo(200);
        awaitReview(item);

        var pull = factory.github().pullRequests(REPOSITORY).stream()
                .filter(candidate -> candidate.head().equals("asf/" + item))
                .findFirst()
                .orElseThrow();
        assertThat(pull.body())
                .contains("## Specification", "approved by `e2e-requester`", "First draft: people are greeted")
                .contains("- `AC-1` The greeting exists\n  - Covered by `" + FakeClaude.COVERING_TEST + "`")
                .contains("- `AC-2` " + FakeClaude.UNCOVERED + "\n  - **No test covers it**: no test can show it");

        var analysed = asked("Analyst", text).size();
        factory.github().checkRun(
                REPOSITORY, factory.github().branch(REPOSITORY, "asf/" + item), "build", "failure", "1 test failed",
                "FAILED: SpecifiedNoteTest\n");
        await().atMost(Duration.ofSeconds(120)).pollInterval(Duration.ofSeconds(1))
                .until(() -> asked("Coder", text).stream().anyMatch(task -> task.contains("FAILED: SpecifiedNoteTest")));
        awaitReview(item);

        assertThat(asked("Coder", text).getLast())
                .contains("The requester approved this specification", "FAILED: SpecifiedNoteTest");
        assertThat(asked("Analyst", text)).hasSize(analysed);
        assertThat(specifications(item)).hasSize(1);
        assertThat(gates(item).valueStream()
                        .filter(gate -> gate.path("subject").asString().equals("SPECIFICATION")))
                .hasSize(1);
    }

    // ------------------------------------------------------------------------------------------------ helpers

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

    private static void cancel(String item) {
        requester.post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
    }

    /** What the agent with this name was told first, in each of its calls about the work with this text. */
    private static List<String> asked(String agent, String text) {
        return claude.requests.stream()
                .filter(request -> request.path("system").asString().contains("You are the " + agent + " agent"))
                .map(request -> request.path("messages").path(0).toString())
                .filter(task -> task.contains(text))
                .toList();
    }

    private static JsonNode specifications(String item) {
        return operator.get().uri("/work-items/{id}/specifications", item).retrieve().body(JsonNode.class);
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

    /** Waits until the pull request is open, and lets the approvers of code decide on the way. */
    private static void awaitReview(String item) {
        await().atMost(Duration.ofSeconds(180)).pollInterval(Duration.ofSeconds(1)).until(() -> {
            var status = item(item).path("status").asString();
            if (status.equals("AWAITING_APPROVAL")) {
                // The work item awaits approval a step before its gate opens: until then the latest one is decided.
                var gate = gates(item).get(0);
                if (gate != null && gate.path("status").asString().equals("OPEN")) {
                    assertThat(gate.path("subject").asString()).isEqualTo("CHANGE");
                    factory.approve(item);
                }
            }
            return status.equals("IN_REVIEW");
        });
    }

    private static JsonNode item(String id) {
        return operator.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
    }

    private static JsonNode awaitStatus(String id, String status) {
        return await().atMost(Duration.ofSeconds(180))
                .until(() -> item(id), shown -> shown.path("status").asString().equals(status));
    }
}
