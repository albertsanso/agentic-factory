package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Delivers to a repository with a GitHub App, which a fake GitHub on this machine plays. Only Claude is fake. */
class PullRequestIT {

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
    void anApprovedChangeBecomesOnePullRequestWithExactlyThePatch() throws Exception {
        var item = submit("pr", "Change code that somebody must look at, as a pull request");
        awaitStatus(item, "AWAITING_APPROVAL", 60);
        assertThat(factory.github().pullRequests("acme/pr")).isEmpty();

        // The work item awaits approval a step before its gate opens.
        await().atMost(Duration.ofSeconds(30)).until(() -> factory.approve(item));
        awaitStatus(item, "DONE", 60);

        var pulls = factory.github().pullRequests("acme/pr");
        assertThat(pulls).hasSize(1);
        var pull = pulls.getFirst();
        assertThat(pull.head()).isEqualTo("asf/" + item);
        assertThat(pull.base()).isEqualTo("main");
        var answer = http.get().uri("/work-items/{id}/pull-request", item).retrieve().body(JsonNode.class);
        assertThat(answer.path("status").asString()).isEqualTo("OPEN");
        assertThat(answer.path("number").asInt()).isEqualTo(pull.number());
        assertThat(answer.path("url").asString()).isEqualTo(pull.url());
        assertThat(factory.github().branches("acme/pr")).containsExactly("asf/" + item, "main");

        // The branch holds the base and one commit with the patch that the control plane collected.
        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        var diff = git(factory.github().repository("acme/pr"), "diff", "main..asf/" + item);
        assertThat(patch).isNotBlank();
        for (var line : patch.lines().filter(l -> l.startsWith("+") && !l.startsWith("+++")).toList()) {
            assertThat(diff).contains(line);
        }
        assertThat(git(factory.github().repository("acme/pr"), "rev-list", "--count", "main..asf/" + item).strip())
                .isEqualTo("1");
        assertThat(factory.github().requests.stream().filter(r -> r.method().equals("POST")
                        && r.path().endsWith("/pulls")))
                .hasSize(1);
    }

    @Test
    void documentationWithoutAGateIsDeliveredToo() throws Exception {
        var item = submit("pr", "Documentation intent: explain the greeting, as a pull request");

        awaitStatus(item, "DONE", 60);

        assertThat(factory.github().pullRequests("acme/pr"))
                .anySatisfy(pull -> assertThat(pull.head()).isEqualTo("asf/" + item));
        assertThat(factory.github().branch("acme/pr", "asf/" + item)).isNotNull();
    }

    @Test
    void aTokenForAnotherRepositoryBlocksTheWorkItemUntilItIsFixed() throws Exception {
        factory.github().issueForRepository = "acme/other";
        String item;
        try {
            item = submit("pr", "Documentation intent: a token for the wrong repository");
            var blocked = awaitStatus(item, "BLOCKED", 60);
            assertThat(blocked.path("blockedReason").asString()).isNotBlank();
            assertThat(factory.github().branch("acme/pr", "asf/" + item)).isNull();
        } finally {
            factory.github().issueForRepository = null;
        }

        http.post().uri("/work-items/{id}/retry", item).retrieve().toBodilessEntity();
        awaitStatus(item, "DONE", 60);
        assertThat(factory.github().branch("acme/pr", "asf/" + item)).isNotNull();
    }

    @Test
    void anExpiredTokenBlocksTheWorkItemToo() throws Exception {
        factory.github().issueExpired = true;
        String item;
        try {
            item = submit("pr", "Documentation intent: an expired token");
            awaitStatus(item, "BLOCKED", 60);
            assertThat(factory.github().branch("acme/pr", "asf/" + item)).isNull();
        } finally {
            factory.github().issueExpired = false;
        }

        http.post().uri("/work-items/{id}/retry", item).retrieve().toBodilessEntity();
        awaitStatus(item, "DONE", 60);
    }

    @Test
    void aRepositoryWithoutGithubEndsWithThePatch() {
        var before = factory.github().pullRequests("acme/pr").size();
        var item = submit("demo", "Documentation intent: nobody opens a pull request");

        awaitStatus(item, "DONE", 60);

        assertThat(factory.github().pullRequests("acme/pr")).hasSize(before);
        var status = http.get()
                .uri("/work-items/{id}/pull-request", item)
                .exchange((_, response) -> response.getStatusCode().value());
        assertThat(status).isEqualTo(404);
    }

    private static String git(Path directory, String... arguments) throws Exception {
        var command = new java.util.ArrayList<String>();
        command.add("git");
        command.addAll(java.util.List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var out = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(out).isZero();
        return out;
    }

    private static String submit(String repository, String text) {
        return http.post()
                .uri("/intents")
                .body(Map.of("repository", repository, "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static JsonNode awaitStatus(String id, String status, int seconds) {
        return await().atMost(Duration.ofSeconds(seconds))
                .until(
                        () -> http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class),
                        item -> item.path("status").asString().equals(status));
    }
}
