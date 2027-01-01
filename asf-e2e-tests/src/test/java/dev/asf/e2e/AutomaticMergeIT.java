package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Low-risk changes that the factory merges by itself, against a fake GitHub. Only Claude and GitHub are fake. Each
 * test writes a file of its own, so that none depends on another.
 */
class AutomaticMergeIT {

    private static final String REPOSITORY = "acme/pr";

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path repositories;

    private static RestClient http;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), repositories).automaticMerge();
        factory.start();
        http = factory.api();
        guard().post()
                .uri("/projects")
                .body(Map.of(
                        "key", "shop",
                        "name", "Shop",
                        "riskClass", "low",
                        "workflow", "simple@1.2.0",
                        "repositories", List.of("pr"),
                        "members", List.of("e2e-requester", "e2e-code-owner", "e2e-security"),
                        "approvers", Map.of(
                                "code-owner", List.of("e2e-code-owner"), "security", List.of("e2e-security")),
                        "automaticMerge", Map.of("highestTier", 0)))
                .retrieve()
                .toBodilessEntity();
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        claude.close();
    }

    @Test
    void aChangeOfDocumentationIsMergedByItselfAndReviewedAfterwards() throws Exception {
        var item = inReview("Merge intent guide: describe the guide");
        pass(item);

        awaitStatus(item, "DONE");

        var shown = pullRequest(item);
        assertThat(shown.path("automaticMerge").path("state").asString()).isEqualTo("MERGED");
        assertThat(shown.path("automaticMerge").path("grounds").path("tier").asInt()).isZero();
        assertThat(factory.github().pullRequests(REPOSITORY))
                .anySatisfy(pull -> assertThat(pull.state()).isEqualTo("closed"));
        var owner = as(factory.approverToken("code-owner"));
        var sample = await().atMost(Duration.ofSeconds(30))
                .ignoreExceptions()
                .until(
                        () -> owner.get().uri("/work-items/{id}/merge-sample", item).retrieve().body(JsonNode.class),
                        found -> found.path("state").asString().equals("WAITING"));
        var decided = owner.post()
                .uri("/work-items/{id}/merge-sample", item)
                .body(Map.of("mergeCommit", sample.path("mergeCommit").asString(), "defect", false))
                .retrieve()
                .body(JsonNode.class);
        assertThat(decided.path("state").asString()).isEqualTo("PASSED");
    }

    @Test
    void aChangeOfOrdinaryCodeWaitsForAPerson() throws Exception {
        var item = inReview("Pull request intent: add a note that somebody must look at");
        pass(item);

        var shown = awaitHeld(item, "TIER");

        assertThat(shown.path("status").asString()).isEqualTo("OPEN");
    }

    @Test
    void aReviewHoldsTheMerge() throws Exception {
        var item = inReview("Merge intent reviewed: describe what somebody reviews");
        factory.github().review(
                REPOSITORY, pullRequest(item).path("number").asInt(), "code-owner-gh", "COMMENTED", "Let me look");
        pass(item);

        var shown = awaitHeld(item, "PEOPLE_REVIEWED");

        assertThat(shown.path("status").asString()).isEqualTo("OPEN");
    }

    @Test
    void theStopHoldsEveryMergeUntilItIsLifted() throws Exception {
        guard().post().uri("/automatic-merging/stop").retrieve().toBodilessEntity();
        String item;
        try {
            item = inReview("Merge intent stopped: describe the stop");
            pass(item);
            awaitHeld(item, "STOPPED");
        } finally {
            guard().post()
                    .uri("/automatic-merging/resume")
                    .body(Map.of("reason", "Looked into it"))
                    .retrieve()
                    .toBodilessEntity();
        }

        awaitStatus(item, "DONE");
        assertThat(pullRequest(item).path("automaticMerge").path("state").asString()).isEqualTo("MERGED");
    }

    @Test
    void aMergeWhoseAnswerNoControlPlaneSawIsRecordedAsTheFactorys() throws Exception {
        var item = inReview("Merge intent lost: describe what gets lost");
        var release = new CountDownLatch(1);
        var reached = new CountDownLatch(1);
        factory.github().holdMergeReached = reached;
        factory.github().holdMergeRelease = release;
        try {
            pass(item);
            assertThat(reached.await(90, TimeUnit.SECONDS)).isTrue();
            factory.kill(Factory.Service.CONTROL_PLANE);
        } finally {
            factory.github().holdMergeRelease = null;
            release.countDown();
        }
        factory.start(Factory.Service.CONTROL_PLANE);

        awaitStatus(item, "DONE");

        var automatic = pullRequest(item).path("automaticMerge");
        assertThat(automatic.path("state").asString()).isEqualTo("MERGED");
        assertThat(automatic.path("grounds").path("checks").get(0).asString()).isEqualTo("test");
    }

    // ---- helpers

    private static RestClient as(String token) {
        return factory.client(Factory.Service.CONTROL_PLANE)
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build();
    }

    private static RestClient guard() {
        return as(factory.guardToken());
    }

    /** A work item of the project in review, its gates approved and its pull request open. */
    private static String inReview(String text) {
        var item = http.post()
                .uri("/intents")
                .body(Map.of("repository", "pr", "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
        await().atMost(Duration.ofSeconds(150)).pollInterval(Duration.ofSeconds(1)).until(() -> {
            var shown = http.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class);
            if (shown.path("status").asString().equals("AWAITING_APPROVAL")) {
                factory.approve(item);
            }
            return shown.path("status").asString().equals("IN_REVIEW");
        });
        return item;
    }

    /** The named check succeeds on the head of the branch of the work item. */
    private static void pass(String item) throws Exception {
        factory.github().checkRun(
                REPOSITORY, factory.github().branch(REPOSITORY, "asf/" + item), "test", "success", "", null);
    }

    private static JsonNode pullRequest(String item) {
        return http.get().uri("/work-items/{id}/pull-request", item).retrieve().body(JsonNode.class);
    }

    private static JsonNode awaitHeld(String item, String reason) {
        return await().atMost(Duration.ofSeconds(90))
                .pollInterval(Duration.ofSeconds(1))
                .until(() -> pullRequest(item), shown -> shown.path("automaticMerge").path("state").asString()
                                .equals("HELD")
                        && shown.path("automaticMerge").path("reasons").toString().contains(reason));
    }

    private static void awaitStatus(String item, String status) {
        await().atMost(Duration.ofSeconds(90)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions().until(() -> http.get()
                .uri("/work-items/{id}", item)
                .retrieve()
                .body(JsonNode.class)
                .path("status")
                .asString()
                .equals(status));
    }
}
