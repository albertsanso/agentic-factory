package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * The preview of a change from its gate to the merge of its pull request: started at the gate, the same through the
 * approval and the delivery, updated by a commit of a person, kept while agents revise, and removed after the merge.
 * The application and the sandboxes are real; GitHub and Claude are not.
 */
class PreviewIT {

    private static final String REPOSITORY = "acme/pr";

    @Test
    void aPreviewFollowsItsChangeFromTheGateToTheMerge(@TempDir Path directory) throws Exception {
        VerificationIT.buildDoorImage(Factory.containerCli());
        var portal = Files.createDirectories(directory.resolve("portal"));
        Files.writeString(portal.resolve("index.html"), "<!doctype html><title>Portal</title>");
        var settings = Map.of(
                Service.CONTROL_PLANE,
                Map.of(
                        "ASF_PORTAL_DIR", portal.toString(),
                        "ASF_SANDBOX_REPOSITORIES_PR_PREVIEW_START_0", "java",
                        "ASF_SANDBOX_REPOSITORIES_PR_PREVIEW_START_1", "App.java",
                        "ASF_SANDBOX_REPOSITORIES_PR_PREVIEW_PORT", "8080",
                        "ASF_SANDBOX_REPOSITORIES_PR_PREVIEW_READY", "/greet"),
                Service.EXECUTION,
                Map.of("ASF_SANDBOX_EGRESS_PROXY_IMAGE", VerificationIT.DOOR_IMAGE));
        try (var claude = new FakeClaude();
                var factory =
                        new Factory(claude.url(), directory, VerificationIT::application, "test-key", settings)) {
            factory.start();
            var http = factory.api();
            var item = http.post().uri("/intents")
                    .body(Map.of("repository", "pr", "text", "Preview intent: greet"))
                    .retrieve().body(JsonNode.class).path("id").asString();
            awaitOpenGate(factory, item);
            var host = "p-" + item + ".preview.localhost";

            http.post().uri("/work-items/{id}/preview", item).retrieve().toBodilessEntity();
            awaitState(http, item, "RUNNING");
            var cookie = visit(factory, item, host);
            assertThat(page(factory, host, cookie)).contains("hello one");
            // What the test counts at its end is seen while it is there.
            assertThat(factory.sandboxes()).anyMatch(name -> name.endsWith("-door"));

            // Approved and delivered: the same change, so no new start.
            var atTheGate = preview(http, item).path("version").asString();
            await().atMost(Duration.ofSeconds(30)).until(() -> factory.approve(item));
            awaitStatus(http, item, "IN_REVIEW");
            Thread.sleep(Duration.ofSeconds(40));
            assertThat(preview(http, item).path("version").asString()).isEqualTo(atTheGate);
            assertThat(generations(factory, item)).isEqualTo(1);

            // A commit of a person shows after the next look at the pull request.
            factory.github().commit(
                    REPOSITORY, "asf/" + item, "greet.sh", "echo 'hello from a person'\n", "committer-gh");
            awaitPage(factory, host, cookie, "hello from a person");

            // Kept while the agents revise, which wait here for a worker.
            factory.kill(Service.WORKER);
            var number = http.get().uri("/work-items/{id}/pull-request", item)
                    .retrieve().body(JsonNode.class).path("number").asInt();
            factory.github().writer(REPOSITORY, "reviewer-gh");
            factory.github().review(REPOSITORY, number, "reviewer-gh", "CHANGES_REQUESTED", "Please say two.");
            awaitStatus(http, item, "IN_PROGRESS");
            await().during(Duration.ofSeconds(35)).atMost(Duration.ofSeconds(45))
                    .until(() -> page(factory, host, cookie).contains("hello from a person"));
            factory.start(Service.WORKER);

            awaitOpenGate(factory, item);
            awaitPage(factory, host, cookie, "hello two");
            await().atMost(Duration.ofSeconds(30)).until(() -> factory.approve(item));
            awaitStatus(http, item, "IN_REVIEW");

            factory.github().merge(REPOSITORY, number);
            awaitStatus(http, item, "DONE");
            awaitState(http, item, "ENDED");
            assertThat(page(factory, host, cookie)).contains("The preview has ended");
            await().atMost(Duration.ofSeconds(90)).until(() -> factory.sandboxes("--all").isEmpty());
        }
    }

    static void awaitOpenGate(Factory factory, String item) {
        await().atMost(Duration.ofSeconds(180)).until(() -> {
            var gates = factory.api().get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class);
            return gates.valueStream().anyMatch(gate -> gate.path("status").asString().equals("OPEN"));
        });
    }

    private static void awaitStatus(RestClient http, String item, String status) {
        await().atMost(Duration.ofSeconds(180)).until(() -> http.get().uri("/work-items/{id}", item)
                .retrieve().body(JsonNode.class).path("status").asString().equals(status));
    }

    private static JsonNode preview(RestClient http, String item) {
        return http.get().uri("/work-items/{id}/preview", item).retrieve().body(JsonNode.class);
    }

    static void awaitState(RestClient http, String item, String state) {
        await().atMost(Duration.ofSeconds(180))
                .until(() -> preview(http, item).path("state").asString("").equals(state));
    }

    private static void awaitPage(Factory factory, String host, String cookie, String text) {
        await().atMost(Duration.ofSeconds(240))
                .pollInterval(Duration.ofSeconds(2))
                .until(() -> page(factory, host, cookie).contains(text));
    }

    private static int generations(Factory factory, String item) throws Exception {
        try (var connection = factory.database();
                var statement = connection.prepareStatement("""
                        select count(*) from preview.generation g
                        join preview.preview p on p.id = g.preview_id where p.work_item_id = ?::uuid""")) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    /** As the portal does: signs in, asks for a visit and enters with its ticket; returns the cookie. */
    static String visit(Factory factory, String item, String host) throws IOException {
        var login = factory.loginOf(factory.approverToken("code-owner"));
        var portal = factory.client(Service.CONTROL_PLANE).build();
        var session = portal.post().uri("/session")
                .headers(headers -> {
                    headers.remove("Authorization");
                    headers.set("X-Asf-Portal", "1");
                })
                .body(Map.of("name", login.name(), "password", login.password()))
                .retrieve().toBodilessEntity().getHeaders().getFirst("Set-Cookie").split(";")[0];
        var url = portal.post().uri("/work-items/{id}/preview/visits", item)
                .headers(headers -> {
                    headers.remove("Authorization");
                    headers.set("Cookie", session);
                    headers.set("X-Asf-Portal", "1");
                })
                .retrieve().body(JsonNode.class).path("url").asString();
        var entered = get(factory, host, url.substring(url.indexOf("/.asf-preview/")), null);
        assertThat(entered).startsWith("HTTP/1.1 303");
        var at = entered.indexOf("asf_preview=");
        return entered.substring(at, entered.indexOf(';', at));
    }

    private static String page(Factory factory, String host, String cookie) throws IOException {
        return get(factory, host, "/greet", cookie);
    }

    /** With a socket, as the client of Java does not let a test choose the host. */
    static String get(Factory factory, String host, String path, String cookie) throws IOException {
        try (var socket = new Socket("127.0.0.1", factory.previewPort())) {
            socket.setSoTimeout(30_000);
            var request = "GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n"
                    + (cookie == null ? "" : "Cookie: " + cookie + "\r\n") + "\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
