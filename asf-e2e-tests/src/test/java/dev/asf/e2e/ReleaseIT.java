package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Releases through the whole factory: work that it delivered and a change of a person are released, signed off by two
 * people and tagged on {@link FakeGitHub}. Only Claude is fake.
 */
class ReleaseIT {

    private static final JsonMapper JSON = new JsonMapper();

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path directory;

    private static RestClient http;

    @BeforeAll
    static void startFactory() throws Exception {
        var workflows = Files.createDirectory(directory.resolve("releasing-workflows"));
        var shipped = Files.readString(Factory.shippedWorkflows().resolve("simple-2.0.0.yaml"));
        Files.writeString(
                workflows.resolve("releasing-1.0.0.yaml"),
                shipped.replace("workflow: simple", "workflow: releasing").replace("version: 2.0.0", "version: 1.0.0")
                        + """
                        release:
                          approvers: [product-owner, security]
                          audit-pack: true
                        """);
        claude = new FakeClaude();
        factory = new Factory(claude.url(), directory, Factory::writeReadme, "test-key",
                Map.of(Factory.Service.CONTROL_PLANE, Map.of(
                        "ASF_WORKFLOWS_DIR", workflows.toString(), "ASF_WORKFLOW", "releasing")));
        factory.start();
        // The environment of the repository whose deployments count.
        var configured = Files.writeString(
                directory.resolve("with-production.yaml"),
                Files.readString(directory.resolve("repositories.yaml")) + """

                        asf.sandbox.repositories.pr.releases.production: production
                        """);
        factory.restart(Factory.Service.CONTROL_PLANE, Map.of("ASF_REPOSITORIES_FILE", configured.toString()));
        http = factory.api();
        // The file that the Coder writes is there already, so that its change is an edit.
        factory.github().commit("acme/pr", "main", "src/main/Note.java", "class Note {}\n", "maintainer");
        var project = Planned.project("released", "releasing@1.0.0", List.of("pr"));
        project.put("members", List.of("e2e-requester", "e2e-code-owner", "e2e-security", "e2e-product-owner"));
        project.put("approvers", Map.of(
                "code-owner", List.of("e2e-code-owner"),
                "security", List.of("e2e-security"),
                "product-owner", List.of("e2e-product-owner")));
        http.post().uri("/projects").body(project).retrieve().toBodilessEntity();
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        claude.close();
    }

    @Test
    void deliveredWorkAndAChangeOfAPersonAreReleasedSignedOffAndTagged() throws Exception {
        var github = factory.github();
        var start = github.branch("acme/pr", "main");
        var first = merged("Pull request intent: the first note of the release");
        var second = merged("Pull request intent: the second note of the release");
        var byPerson = mergedByPerson("by-hand", "docs/hand.md");

        var prepared = post("/projects/released/releases", Map.of("version", "1.0", "from", Map.of("pr", start)));
        var number = prepared.path("number").asInt();
        var release = read(number);
        var head = github.branch("acme/pr", "main");
        // Merged after the release was read: it is for the next one.
        var meanwhile = mergedByPerson("later", "docs/later.md");

        var repository = release.path("repositories").get(0);
        assertThat(repository.path("commit").asString()).isEqualTo(head);
        assertThat(repository.path("work").valueStream().map(work -> work.path("workItemId").asString()))
                .containsExactlyInAnyOrder(first, second);
        assertThat(repository.path("outside").valueStream().map(other -> other.path("pullRequest").asInt()))
                .containsExactly(byPerson);
        // Each work item of the factory has no requirement and one criterion that no test covers.
        assertThat(release.path("openPoints").valueStream().map(point -> point.path("kind").asString()))
                .containsExactlyInAnyOrder(
                        "OUTSIDE_CHANGE", "NO_REASON", "NO_REASON", "UNTESTED_CRITERION", "UNTESTED_CRITERION");
        var held = post(number, "submit", Map.of("revision", release.path("revision").asInt()), 409);
        assertThat(held.path("detail").asString()).contains("The sign-off cannot open");

        var stated = post(number, "statements", Map.of(
                "revision", release.path("revision").asInt(),
                "text", "Written by hand and read by a colleague",
                "covers", release.path("openPoints").valueStream()
                        .map(point -> point.path("key").asString())
                        .toList()), 200);
        var submitted = post(number, "submit", Map.of("revision", stated.path("revision").asInt()), 200);
        assertThat(submitted.path("status").asString()).isEqualTo("IN_SIGN_OFF");
        var digest = submitted.path("signOff").path("digest").asString();

        approve(number, "product-owner", digest);
        assertThat(github.tags("acme/pr")).isEmpty();
        approve(number, "security", digest);

        var released = await().atMost(Duration.ofSeconds(60))
                .until(() -> release(number), found -> found.path("status").asString().equals("RELEASED"));
        assertThat(released.path("repositories").get(0).path("tag").asString()).isEqualTo("v1.0");
        assertThat(github.tags("acme/pr")).containsExactly("v1.0");
        assertThat(github.taggedCommit("acme/pr", "v1.0")).isEqualTo(head);
        assertThat(github.tagMessage("acme/pr", "v1.0")).contains("Release 1.0 of project released", digest);
        assertPackIsWhole(number, List.of(first, second));

        assertThat(release(number).path("awaitingProduction").valueStream().map(JsonNode::asString))
                .containsExactly("pr");
        github.deployment("acme/pr", head, "production", "success");
        var live = awaitDeployments(number, 1);
        assertThat(live.path("deployments").get(0).path("beforeSignOff").asBoolean()).isFalse();
        assertThat(live.path("deployments").get(0).path("reportedBy").isNull()).isTrue();
        assertThat(live.path("awaitingProduction")).isEmpty();
        await().atMost(Duration.ofSeconds(30)).until(() -> !http.get()
                .uri("/work-items/{id}/release", first)
                .retrieve()
                .body(JsonNode.class)
                .path("deployments")
                .isEmpty());
        await().atMost(Duration.ofSeconds(30)).until(() -> http.get()
                        .uri("/delivery-figures?days=7")
                        .retrieve()
                        .body(JsonNode.class)
                        .path("timeToProduction")
                        .path("count")
                        .asInt()
                == 2);

        var next = post("/projects/released/releases", Map.of("version", "1.1"));
        var following = read(next.path("number").asInt()).path("repositories").get(0);
        assertThat(following.path("from").asString()).isEqualTo(head);
        assertThat(following.path("outside").valueStream().map(other -> other.path("pullRequest").asInt()))
                .containsExactly(meanwhile);
        assertThat(following.path("work")).isEmpty();
        var later = next.path("number").asInt();

        // Deployed by a pipeline before anybody signed it off.
        var reported = post(later, "deployments", Map.of(
                "repository", "pr", "environment", "production", "deployedAt", java.time.Instant.now().toString()), 200);
        assertThat(reported.path("deployments").get(0).path("beforeSignOff").asBoolean()).isTrue();
        assertThat(reported.path("status").asString()).isNotEqualTo("RELEASED");

        // The earlier release is deployed again: a rollback.
        github.deployment("acme/pr", head, "production", "success");
        var rolledBack = awaitDeployments(number, 2);
        assertThat(rolledBack.path("status").asString()).isEqualTo("RELEASED");
    }

    private static JsonNode awaitDeployments(int number, int count) {
        return await().atMost(Duration.ofSeconds(60))
                .until(() -> release(number), found -> found.path("deployments").size() == count);
    }

    /** The files of the pack have the hashes that its manifest says, and name each work item and the statement. */
    private static void assertPackIsWhole(int number, List<String> items) throws Exception {
        var zip = http.get()
                .uri("/projects/released/releases/{number}/audit-pack", number)
                .retrieve()
                .body(byte[].class);
        var files = new LinkedHashMap<String, byte[]>();
        try (var in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (var entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                files.put(entry.getName(), in.readAllBytes());
            }
        }
        for (var file : JSON.readTree(files.get("manifest.json")).path("files")) {
            var name = file.path("name").asString();
            assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(files.get(name))))
                    .as(name)
                    .isEqualTo(file.path("sha256").asString());
        }
        assertThat(files).containsKeys("sign-off.json", "statements.json");
        for (var item : items) {
            assertThat(files).containsKey("work-items/" + item + ".json");
            assertThat(new String(files.get("traceability.csv"))).contains(item);
        }
    }

    /** Submits an intent, approves what it asks for and merges its pull request. Returns the work item. */
    private static String merged(String intent) throws Exception {
        var item = http.post()
                .uri("/intents")
                .body(Map.of("repository", "pr", "text", intent))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
        await().atMost(Duration.ofSeconds(180)).until(() -> {
            factory.approve(item);
            return status(item).equals("IN_REVIEW");
        });
        var pull = http.get().uri("/work-items/{id}/pull-request", item).retrieve().body(JsonNode.class);
        factory.github().merge("acme/pr", pull.path("number").asInt());
        await().atMost(Duration.ofSeconds(60)).until(() -> status(item).equals("DONE"));
        return item;
    }

    private static int mergedByPerson(String branch, String file) throws Exception {
        var github = factory.github();
        github.createBranch("acme/pr", branch, "main");
        github.commit("acme/pr", branch, file, "By hand\n", "eve-gh");
        var number = github.openByPerson("acme/pr", branch, "A change by hand: " + branch, "", "eve-gh", "acme/pr");
        github.merge("acme/pr", number);
        return number;
    }

    private static String status(String item) {
        return http.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class).path("status").asString();
    }

    private static JsonNode release(int number) {
        return http.get()
                .uri("/projects/released/releases/{number}", number)
                .retrieve()
                .body(JsonNode.class);
    }

    private static JsonNode read(int number) {
        return await().atMost(Duration.ofSeconds(60))
                .until(() -> release(number), found -> !found.path("reading").asBoolean());
    }

    private static JsonNode post(String uri, Map<String, Object> body) {
        return http.post().uri(uri).body(body).retrieve().body(JsonNode.class);
    }

    private static JsonNode post(int number, String action, Map<String, Object> body, int status) {
        return http.post()
                .uri("/projects/released/releases/{number}/{action}", number, action)
                .body(body)
                .exchange((_, response) -> {
                    assertThat(response.getStatusCode().value()).as(action).isEqualTo(status);
                    return response.bodyTo(JsonNode.class);
                });
    }

    private static void approve(int number, String role, String digest) {
        factory.client(Factory.Service.CONTROL_PLANE)
                .build()
                .post()
                .uri("/projects/released/releases/{number}/approve", number)
                .header("Authorization", "Bearer " + factory.approverToken(role))
                .body(Map.of("role", role, "digest", digest))
                .retrieve()
                .toBodilessEntity();
    }
}
