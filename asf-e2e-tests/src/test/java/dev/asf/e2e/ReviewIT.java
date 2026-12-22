package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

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

/** Reviews pull requests of people on a fake GitHub, with real sandboxes. Only Claude is fake. */
class ReviewIT {

    private static final String REPOSITORY = "acme/pr";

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
    void findingsArePostedAsOneCommentReviewAndASecondReviewBuildsOnThem() throws Exception {
        var number = pullRequest("feature", "Add the feature", REPOSITORY);

        var item = request(number);
        awaitStatus(item, "DONE");

        var posted = factory.github().posted.stream().filter(review -> review.number() == number).toList();
        assertThat(posted).hasSize(1);
        assertThat(posted.getFirst().event()).isEqualTo("COMMENT");
        assertThat(posted.getFirst().comments())
                .extracting(FakeGitHub.Comment::line)
                .containsExactly(1, 2);
        assertThat(posted.getFirst().body()).contains("Risk: tier", "Test the feature", "did not run");

        // A new commit, and a second request.
        var head = factory.github()
                .commit(REPOSITORY, "feature", "Feature.java", "class Feature {\n  int a;\n  int b;\n}\n", "someone");
        var second = request(number);
        awaitStatus(second, "DONE");

        var again = factory.github().posted.stream().filter(review -> review.number() == number).toList();
        assertThat(again).hasSize(2);
        assertThat(again.getLast().commit()).isEqualTo(head);
        assertThat(again.getLast().body())
                .contains("1 earlier finding(s) fixed", "A second problem")
                .doesNotContain("A first problem");
        assertThat(again.getLast().comments())
                .singleElement()
                .satisfies(comment -> assertThat(comment.body()).contains("A third problem"));
        var review = http.get().uri("/work-items/{id}/review", second).retrieve().body(JsonNode.class);
        assertThat(review.path("findings").findValuesAsString("state")).containsExactly("FIXED", "OPEN", "NEW");
    }

    @Test
    void anAgentThatEditsFilesChangesNothingForTheNextStageOrTheRepository() throws Exception {
        var number = pullRequest("meddled", "Meddling with the feature", REPOSITORY);
        var branches = factory.github().branches(REPOSITORY);
        var head = factory.github().branch(REPOSITORY, "meddled");
        var main = factory.github().branch(REPOSITORY, "main");

        var item = request(number);
        awaitStatus(item, "DONE");

        assertThat(factory.github().posted)
                .filteredOn(review -> review.number() == number)
                .singleElement()
                .satisfies(review -> assertThat(review.body()).contains("sandbox clean"));
        assertThat(factory.github().branches(REPOSITORY)).isEqualTo(branches);
        assertThat(factory.github().branch(REPOSITORY, "meddled")).isEqualTo(head);
        assertThat(factory.github().branch(REPOSITORY, "main")).isEqualTo(main);
    }

    @Test
    void aForkIsRefused() throws Exception {
        var number = pullRequest("from-a-fork", "Add it", "someone/pr");

        var response = http.post()
                .uri("/pull-request-reviews")
                .body(Map.of("repository", "pr", "pullRequest", number))
                .exchange((_, answer) -> List.of(
                        String.valueOf(answer.getStatusCode().value()),
                        new String(answer.getBody().readAllBytes())));

        assertThat(response.getFirst()).isEqualTo("409");
        assertThat(response.getLast()).contains("forks");
        assertThat(factory.github().posted).noneMatch(review -> review.number() == number);
    }

    private static int pullRequest(String branch, String title, String headRepository) throws Exception {
        factory.github().createBranch(REPOSITORY, branch);
        factory.github().commit(REPOSITORY, branch, "Feature.java", "class Feature {\n  int a;\n}\n", "someone");
        return factory.github()
                .openByPerson(REPOSITORY, branch, title, "Please look", "someone", headRepository);
    }

    private static String request(int number) {
        return http.post()
                .uri("/pull-request-reviews")
                .body(Map.of("repository", "pr", "pullRequest", number))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static void awaitStatus(String item, String status) {
        await().atMost(Duration.ofSeconds(150))
                .pollInterval(Duration.ofSeconds(1))
                .until(() -> http.get()
                        .uri("/work-items/{id}", item)
                        .retrieve()
                        .body(JsonNode.class)
                        .path("status")
                        .asString()
                        .equals(status));
    }
}
