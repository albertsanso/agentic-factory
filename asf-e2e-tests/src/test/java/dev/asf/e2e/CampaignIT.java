package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.e2e.Factory.Service;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * One change across repositories on the fake GitHub: {@code alpha} and {@code beta} are of the project {@code shop},
 * {@code gamma} and {@code delta} of the default one. {@code beta} has a file whose name makes the agents fail, as the
 * intent of its work names what the search found. Sandboxes are real; the search is that of the stub of the scanners.
 */
class CampaignIT {

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path directory;

    @BeforeAll
    static void start() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(
                        claude.url(), directory, Factory::writeReadme, "test-key",
                        Map.of(Service.CONTROL_PLANE, Map.of(
                                "ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString(),
                                "ASF_CAMPAIGN_INTERVAL", "1s")))
                .campaignRepositories(Map.of(
                        "alpha", Map.of("upgrade.txt", "NEEDS-UPDATE\n"),
                        "beta", Map.of("broken report.txt", "NEEDS-UPDATE\nNEEDS-PATCH\n"),
                        "gamma", Map.of("upgrade.txt", "NEEDS-UPDATE\n", "patch.txt", "NEEDS-PATCH\n"),
                        "delta", Map.of("upgrade.txt", "NEEDS-UPDATE\n")));
        factory.start();
        factory.api().post().uri("/projects")
                .body(Map.of(
                        "key", "shop",
                        "name", "Shop",
                        "riskClass", "low",
                        "workflow", "simple@2.0.0",
                        "repositories", List.of("alpha", "beta"),
                        "members", List.of("e2e-requester", "e2e-code-owner", "e2e-security"),
                        "approvers", Map.of(
                                "code-owner", List.of("e2e-code-owner"), "security", List.of("e2e-security"))))
                .retrieve().toBodilessEntity();
    }

    @AfterAll
    static void stop() {
        if (factory != null) {
            factory.close();
        }
        if (claude != null) {
            claude.close();
        }
    }

    @Test
    void thePilotIsMergedThenTheOthersStartWithinTheLimitsAndTheCampaignEnds() throws Exception {
        var id = create("Move off the old library", "NEEDS-UPDATE", 50);
        var searched = searched(id);
        assertThat(found(searched)).containsExactlyInAnyOrder("alpha", "beta", "gamma", "delta");
        assertThat(repository(searched, "pr").path("search").asString()).isEqualTo("NOT_FOUND");
        assertThat(repository(searched, "demo").path("delivers").asBoolean()).isFalse();
        start(id, List.of("alpha", "beta", "gamma", "delta"), List.of("alpha"));

        var pilot = awaitState(id, "alpha", "IN_REVIEW");
        for (var waiting : List.of("beta", "gamma", "delta")) {
            assertThat(repository(pilot, waiting).path("state").asString()).as(waiting).isEqualTo("WAITING");
        }
        // It started from the brief: no specification was written, and nobody was asked for one.
        var workItem = repository(pilot, "alpha").path("workItemId").asString();
        var specification = get("/work-items/" + workItem + "/specifications").get(0);
        assertThat(specification.path("runId").isNull()).isTrue();
        assertThat(specification.path("approvedBy").asString()).isNotBlank();
        merge("alpha", pilot);

        // beta fails; of the default project delta starts, first by name, and gamma waits for it.
        var second = awaitState(id, "delta", "IN_REVIEW");
        assertThat(repository(second, "gamma").path("state").asString()).isEqualTo("WAITING");
        var blocked = awaitState(id, "beta", "BLOCKED");
        assertThat(blocked.path("status").asString()).isEqualTo("RUNNING");
        merge("delta", second);
        merge("gamma", awaitState(id, "gamma", "IN_REVIEW"));

        var open = awaitState(id, "gamma", "MERGED");
        assertThat(open.path("status").asString()).isEqualTo("RUNNING");
        factory.api().post()
                .uri("/work-items/{id}/cancel", repository(open, "beta").path("workItemId").asString())
                .retrieve().toBodilessEntity();
        var done = await(id, campaign -> campaign.path("status").asString().equals("DONE"));
        assertThat(done.path("done").asInt()).isEqualTo(3);
        assertThat(done.path("failed").asInt()).isEqualTo(1);
    }

    @Test
    void aFailedPilotStopsTheCampaignAndNothingElseIsTouched() {
        var id = create("Apply the patch", "NEEDS-PATCH", 30);
        searched(id);
        start(id, List.of("beta", "gamma"), List.of("beta"));

        var stopped = await(id, campaign -> campaign.path("status").asString().equals("STOPPED"));

        assertThat(stopped.path("stopCause").asString()).isEqualTo("FAILURES");
        assertThat(repository(stopped, "beta").path("state").asString()).isEqualTo("BLOCKED");
        assertThat(repository(stopped, "gamma").path("state").asString()).isEqualTo("WAITING");
        assertThat(repository(stopped, "gamma").path("workItemId").isNull()).isTrue();
        factory.api().post()
                .uri("/campaigns/{id}/end", id)
                .body(Map.of("revision", stopped.path("revision").asInt(), "cancelWork", true))
                .retrieve().toBodilessEntity();
    }

    private static String create(String title, String text, int maxFailedPercent) {
        return factory.api().post().uri("/campaigns")
                .body(Map.of(
                        "title", title,
                        "instructions", "Change what holds the marker.",
                        "criteria", List.of("The marker is gone"),
                        "search", Map.of("kind", "text", "text", text),
                        "limits", Map.of("maxOpenPerProject", 1, "maxFailedPercent", maxFailedPercent)))
                .retrieve().body(JsonNode.class).path("id").asString();
    }

    private static void start(String id, List<String> targets, List<String> pilot) {
        var chosen = factory.api().put().uri("/campaigns/{id}/targets", id)
                .body(Map.of(
                        "revision", get("/campaigns/" + id).path("revision").asInt(),
                        "targets", targets,
                        "pilot", pilot))
                .retrieve().body(JsonNode.class);
        factory.api().post().uri("/campaigns/{id}/start", id)
                .body(Map.of("revision", chosen.path("revision").asInt()))
                .retrieve().toBodilessEntity();
    }

    private static JsonNode searched(String id) {
        return await(id, campaign -> campaign.path("repositories").valueStream()
                .noneMatch(repository -> repository.path("search").asString().equals("WAITING")));
    }

    private static List<String> found(JsonNode campaign) {
        return campaign.path("repositories").valueStream()
                .filter(repository -> repository.path("search").asString().equals("FOUND"))
                .map(repository -> repository.path("name").asString())
                .toList();
    }

    private static JsonNode repository(JsonNode campaign, String name) {
        return campaign.path("repositories").valueStream()
                .filter(repository -> repository.path("name").asString().equals(name))
                .findFirst()
                .orElseThrow();
    }

    /** Waits for the state of one repository, and approves the gates of its work that open meanwhile. */
    private static JsonNode awaitState(String id, String name, String state) {
        return await(id, campaign -> {
            campaign.path("repositories").valueStream()
                    .filter(repository -> !repository.path("workItemId").isNull())
                    .filter(repository -> repository.path("state").asString().equals("IN_PROGRESS"))
                    .forEach(repository -> factory.approve(repository.path("workItemId").asString()));
            return repository(campaign, name).path("state").asString().equals(state);
        });
    }

    private static JsonNode await(String id, Predicate<JsonNode> condition) {
        return org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(300))
                .pollInterval(Duration.ofSeconds(1))
                .until(() -> get("/campaigns/" + id), condition::test);
    }

    private static void merge(String repository, JsonNode campaign) throws Exception {
        var number = repository(campaign, repository).path("pullRequest").path("number").asInt();
        factory.github().merge("acme/" + repository, number);
    }

    private static JsonNode get(String path) {
        return factory.api().get().uri(path).retrieve().body(JsonNode.class);
    }
}
