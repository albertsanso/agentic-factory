package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.channels.adapter.slack.FakeSlack;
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

/** Failed builds are diagnosed: the five processes with real sandboxes, a fake GitHub and a fake Claude. */
class BuildTriageIT {

    private static final String REPOSITORY = "acme/pr";

    private static FakeClaude claude;
    private static FakeSlack slack;
    private static Factory factory;

    @TempDir
    static Path repositories;

    private static RestClient http;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        slack = new FakeSlack();
        factory = new Factory(claude.url(), repositories).slack(slack).watchBuilds();
        factory.start();
        http = factory.api();
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        slack.close();
        claude.close();
    }

    @Test
    void aRequestedDiagnosisIsOneCommentReviewAndChangesNothing() throws Exception {
        var number = pullRequest("broken", "Break the build", REPOSITORY);
        var head = factory.github().branch(REPOSITORY, "broken");
        factory.github().checkRun(REPOSITORY, head, "build", "failure", "1 failed", "expected hello\n");

        var item = request(number);
        awaitStatus(item, "DONE");

        var posted = factory.github().posted.stream().filter(review -> review.number() == number).toList();
        assertThat(posted).singleElement().satisfies(review -> {
            assertThat(review.event()).isEqualTo("COMMENT");
            assertThat(review.commit()).isEqualTo(head);
            assertThat(review.comments()).isEmpty();
            assertThat(review.body())
                    .contains(head, "a defect in the code", "failed again when it was run again", "Restore the greeting")
                    .doesNotContain("f".repeat(40), " @maintainer ");
        });
        assertThat(factory.github().branch(REPOSITORY, "broken")).isEqualTo(head);
        var shown = http.get().uri("/work-items/{id}/diagnosis", item).retrieve().body(JsonNode.class);
        assertThat(shown.path("state").asString()).isEqualTo("POSTED");
        assertThat(shown.path("diagnosis").path("cause").asString()).isEqualTo("code");
        assertThat(http.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class).path("kind").asString())
                .isEqualTo("DIAGNOSIS");
        // Nothing was to be delivered, so nothing of a delivery is missing.
        var provenance = http.get().uri("/work-items/{id}/provenance", item).retrieve().body(JsonNode.class);
        assertThat(provenance.path("missing").toString()).doesNotContain("DELIVERY", "PULL_REQUEST", "JOURNAL");
    }

    @Test
    void aFlakyBuildGetsItsCommentWithoutARun() throws Exception {
        var number = pullRequest("flaky", "A flaky build", REPOSITORY);
        var head = factory.github().branch(REPOSITORY, "flaky");
        factory.github().flakyCheck(REPOSITORY, head, "build", "sometimes\n");
        var runs = claude.requests.size();

        var item = request(number);
        awaitStatus(item, "DONE");

        assertThat(factory.github().posted)
                .filteredOn(review -> review.number() == number)
                .singleElement()
                .satisfies(review -> assertThat(review.body()).contains("flaky", "`build`"));
        assertThat(claude.requests.subList(runs, claude.requests.size()))
                .noneMatch(r -> r.path("system").asString().contains("Build Analyst")
                        && r.path("messages").path(0).toString().contains(head));
    }

    @Test
    void aForkAndAGreenBuildAreRefused() throws Exception {
        var fork = pullRequest("from-a-fork", "Add it", "someone/pr");
        var green = pullRequest("green", "All well", REPOSITORY);
        factory.github().checkRun(
                REPOSITORY, factory.github().branch(REPOSITORY, "green"), "build", "success", "", null);

        assertThat(refusal(fork)).contains("409", "forks");
        assertThat(refusal(green)).contains("409", "No check of the latest commit");
        assertThat(factory.github().posted).noneMatch(review -> review.number() == fork || review.number() == green);
    }

    @Test
    void aBrokenMainBranchIsDiagnosedOnceUntilItPassesAndAgainWhenItBreaksAgain() throws Exception {
        var first = main("one");
        factory.github().checkRun(REPOSITORY, first, "build", "failure", "1 failed", "expected hello\n");

        var comment = awaitComment(first);
        assertThat(comment.body())
                .contains(first, "a defect in the code", "`" + first + "`")
                .doesNotContain(" @maintainer ");
        await().atMost(Duration.ofSeconds(90))
                .until(() -> slack.messages(Factory.COMMITTER_ACCOUNT).stream()
                        .anyMatch(message -> message.headline().equals("A base branch is broken")));
        assertThat(slack.messages(Factory.OPERATOR_ACCOUNT))
                .noneMatch(message -> message.headline().equals("A base branch is broken"));

        var second = main("two");
        factory.github().checkRun(REPOSITORY, second, "build", "failure", "1 failed", "still\n");
        pause();
        assertThat(factory.github().commitComments).noneMatch(c -> c.commit().equals(second));

        var fixed = main("three");
        factory.github().checkRun(REPOSITORY, fixed, "build", "success", "", null);
        pause();
        var again = main("four");
        factory.github().checkRun(REPOSITORY, again, "build", "failure", "1 failed", "again\n");

        awaitComment(again);
        assertThat(factory.github().commitComments).filteredOn(c -> c.commit().equals(first)).hasSize(1);
    }

    private static String main(String content) throws Exception {
        return factory.github().commit(REPOSITORY, "main", "build.txt", content + "\n", "committer-gh");
    }

    private static FakeGitHub.CommitComment awaitComment(String commit) {
        return await().atMost(Duration.ofSeconds(180))
                .pollInterval(Duration.ofSeconds(1))
                .until(
                        () -> factory.github().commitComments.stream()
                                .filter(c -> c.commit().equals(commit))
                                .findFirst()
                                .orElse(null),
                        c -> c != null);
    }

    /** Some looks of the watch, so that what it would do has happened. */
    private static void pause() throws InterruptedException {
        Thread.sleep(Duration.ofSeconds(15).toMillis());
    }

    private static String refusal(int number) {
        return http.post()
                .uri("/build-diagnoses")
                .body(Map.of("repository", "pr", "pullRequest", number))
                .exchange((_, answer) -> answer.getStatusCode().value() + " "
                        + new String(answer.getBody().readAllBytes()));
    }

    private static int pullRequest(String branch, String title, String headRepository) throws Exception {
        factory.github().createBranch(REPOSITORY, branch);
        factory.github().commit(REPOSITORY, branch, "Feature.java", "class Feature {\n  int a;\n}\n", "someone");
        return factory.github()
                .openByPerson(REPOSITORY, branch, title, "Please look", "someone", headRepository);
    }

    private static String request(int number) {
        return http.post()
                .uri("/build-diagnoses")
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
