package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.file.Files;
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
 * Requests for tests with real sandboxes and a fake GitHub. The repository measures its coverage with a script that
 * counts 2 of 10 lines as run, one more for each line of a test that asserts, and that fails like a build with a
 * failing test. Only Claude is fake.
 */
class TestGenerationIT {

    private static final String REPOSITORY = "acme/pr";

    private static final String BEFORE = "20.0% (2 of 10 lines) before";

    private static final String RAISED = BEFORE + ", 40.0% (4 of 10 lines) with the change";

    private static FakeClaude claude;
    private static Factory factory;
    private static RestClient http;

    @TempDir
    static Path repositories;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        var coverage = "ASF_SANDBOX_REPOSITORIES_PR_COVERAGE_";
        factory = new Factory(
                claude.url(),
                repositories,
                TestGenerationIT::write,
                "test-key",
                Map.of(Factory.Service.CONTROL_PLANE, Map.of(
                        coverage + "COMMAND_0", "sh",
                        coverage + "COMMAND_1", "coverage.sh",
                        coverage + "REPORT", "target/lcov.info",
                        coverage + "FORMAT", "lcov")));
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

    private static void write(Path repository) throws Exception {
        Files.createDirectories(repository.resolve("src/main/java"));
        Files.writeString(repository.resolve(FakeClaude.PRODUCT), "class Greeting {}\n");
        Files.writeString(repository.resolve("coverage.sh"), """
                set -e
                if grep -rqs FAILING-TEST src/test; then exit 1; fi
                asserting=$( { grep -rhs assert src/test || true; } | wc -l)
                mkdir -p target
                printf 'SF:%s\\nLF:10\\nLH:%s\\nend_of_record\\n' src/main/java/Greeting.java $((2 + asserting)) \\
                    > target/lcov.info
                """);
        Factory.writeReadme(repository);
    }

    @Test
    void testsThatRaiseTheCoverageBecomeAPullRequestThatShowsBothValuesWithoutAGate() throws Exception {
        var item = request("Tests raise");

        awaitStatus(item, "IN_REVIEW");

        assertThat(body(item)).contains("## Coverage", RAISED);
        assertThat(get("/work-items/{id}/gates", item)).isEmpty();
        assertThat(factory.github().branch(REPOSITORY, "asf/" + item)).isNotNull();
        assertThat(get("/work-items/{id}", item).path("workflow").asString()).isEqualTo("tests@1.0.0");
    }

    @Test
    void aChangedProductFileReturnsToTheWriterWithItsNameAndBlocksAfterTheLastRound() {
        var item = request("Tests product");

        var blocked = awaitStatus(item, "BLOCKED");

        assertThat(blocked.path("stage").asString()).isEqualTo("check");
        assertThat(blocked.path("blockedReason").asString()).contains("test-only");
        assertThat(tasks(item, "found " + FakeClaude.PRODUCT)).isNotEmpty();
        assertThat(factory.github().pullRequests(REPOSITORY))
                .noneMatch(pull -> pull.head().equals("asf/" + item));
    }

    @Test
    void aFailingTestReturnsToTheWriterAndDoesNotBlock() {
        var item = request("Tests failing");

        awaitStatus(item, "IN_REVIEW");

        assertThat(tasks(item, "the build ended with exit code 1")).isNotEmpty();
        assertThat(body(item)).contains(RAISED);
    }

    @Test
    void aDefectIsInTheDescriptionAndWithoutAPassingTestInTheReports() {
        var withTests = request("Tests defect");
        awaitStatus(withTests, "IN_REVIEW");
        assertThat(body(withTests)).contains(FakeClaude.DEFECT);

        var only = request("Tests defect only");
        awaitStatus(only, "DONE");

        assertThat(factory.github().pullRequests(REPOSITORY))
                .noneMatch(pull -> pull.head().equals("asf/" + only));
        var write = get("/work-items/{id}/reports", only).get(0);
        assertThat(write.path("role").asString()).isEqualTo("test-writer");
        assertThat(write.path("findings").get(0).path("problem").asString()).isEqualTo(FakeClaude.DEFECT);
    }

    @Test
    void afterAPersonPushedProductCodeTheRoundOfTheirReviewIsDelivered() throws Exception {
        var item = request("Tests raise, then a person writes to the branch");
        awaitStatus(item, "IN_REVIEW");
        var person = factory.github().commit(
                REPOSITORY, "asf/" + item, "src/main/java/Extra.java", "class Extra {}\n", "committer-gh");
        factory.github().writer(REPOSITORY, "reviewer-gh");
        var number = get("/work-items/{id}/pull-request", item).path("number").asInt();
        factory.github().review(REPOSITORY, number, "reviewer-gh", "CHANGES_REQUESTED", "Say what it greets.");

        await().atMost(Duration.ofSeconds(120))
                .until(() -> get("/work-items/{id}/pull-request", item).path("feedback").size() == 1);
        // The product file raises the tier, so the round waits at the gate.
        await().atMost(Duration.ofSeconds(240))
                .pollInterval(Duration.ofSeconds(1))
                .until(() -> {
                    var status = get("/work-items/{id}", item).path("status").asString();
                    assertThat(status).isNotEqualTo("BLOCKED");
                    if (status.equals("AWAITING_APPROVAL")) {
                        factory.approve(item);
                    }
                    var head = factory.github().branch(REPOSITORY, "asf/" + item);
                    return status.equals("IN_REVIEW") && !head.equals(person);
                });

        assertThat(factory.github().branch(REPOSITORY, "asf/" + item)).isNotEqualTo(person);
    }

    private static String request(String notes) {
        return http.post()
                .uri("/test-generations")
                .body(Map.of("repository", "pr", "path", "src/main/java", "notes", notes + " [" + notes.length() + "]"))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static JsonNode get(String path, String id) {
        return http.get().uri(path, id).retrieve().body(JsonNode.class);
    }

    private static JsonNode awaitStatus(String id, String status) {
        return await().atMost(Duration.ofSeconds(240))
                .until(() -> get("/work-items/{id}", id), item -> item.path("status").asString().equals(status));
    }

    private static String body(String item) {
        return factory.github().pullRequests(REPOSITORY).stream()
                .filter(pull -> pull.head().equals("asf/" + item))
                .findFirst()
                .orElseThrow()
                .body();
    }

    /** The first messages of the runs of this request that hold the text. */
    private static List<String> tasks(String item, String text) {
        var marker = get("/work-items/{id}", item).path("description").asString().lines().reduce((_, last) -> last)
                .orElseThrow();
        return claude.requests.stream()
                .map(request -> request.path("messages").path(0).toString())
                .filter(task -> task.contains(marker) && task.contains(text))
                .toList();
    }
}
