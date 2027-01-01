package dev.asf.platform.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GitHubClientTest {

    private record Answer(int status, String body) {}

    private record Request(String method, String path, String body) {}

    private final ArrayDeque<Answer> answers = new ArrayDeque<>();
    private final List<Request> requests = new ArrayList<>();
    private HttpServer server;
    private GitHubHttp http;
    private GitHubApp app;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new Request(exchange.getRequestMethod(), exchange.getRequestURI().getPath(), body));
            var answer = answers.removeFirst();
            var bytes = answer.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(answer.status(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        var json = JsonMapper.builder().build();
        http = new GitHubHttp(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                HttpClient.newHttpClient(),
                json,
                Duration.ofSeconds(5),
                "test");
        var keys = KeyPairGenerator.getInstance("RSA");
        keys.initialize(2048);
        app = new GitHubApp("4242", keys.generateKeyPair().getPrivate(), http, json, Clock.systemUTC());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void answer(int status, String body) {
        answers.add(new Answer(status, body));
    }

    @Test
    void theIssueTokenHasTheRightToIssuesOfOneRepositoryAlone() {
        answer(200, "{\"id\":7}");
        answer(201, "{\"token\":\"ghs_secret\"}");

        var token = app.issueToken("acme/demo").orElseThrow();

        assertEquals("ghs_secret", token.value());
        assertFalse(token.toString().contains("ghs_secret"));
        var sent = JsonMapper.builder().build().readTree(requests.getLast().body());
        assertEquals("[\"demo\"]", sent.path("repositories").toString());
        assertEquals("{\"issues\":\"write\"}", sent.path("permissions").toString());
    }

    @Test
    void aRightThatWasNotAcceptedGivesNoToken() {
        answer(200, "{\"id\":7}");
        answer(422, "{\"message\":\"not granted\"}");

        assertTrue(app.issueToken("acme/demo").isEmpty());
    }

    @Test
    void graphqlGivesTheData() {
        answer(200, "{\"data\":{\"a\":1}}");

        assertEquals(1, http.graphql("tok", "query { a }", Map.of(), "read").path("a").asInt());
        assertEquals("/graphql", requests.getLast().path());
    }

    @Test
    void errorsInsideAnAnswerWithStatus200AreFailures() {
        answer(200, "{\"data\":null,\"errors\":[{\"type\":\"NOT_FOUND\",\"message\":\"Could not resolve ghs_tok\"}]}");
        var refused = assertThrows(
                GitHubRefused.class, () -> http.graphql("ghs_tok", "query", Map.of(), "read an issue"));
        assertEquals(404, refused.status());
        assertFalse(refused.getMessage().contains("ghs_tok"));

        answer(200, "{\"errors\":[{\"type\":\"RATE_LIMITED\",\"message\":\"slow down ghs_tok\"}]}");
        var limited = assertThrows(GitHubUnavailable.class, () -> http.graphql("ghs_tok", "query", Map.of(), "read"));
        assertFalse(limited.getMessage().contains("ghs_tok"));
    }

    @Test
    void rateLimitsAndServerFailuresMayPass() {
        for (var failed : List.of(
                new Answer(429, "{}"), new Answer(502, "{}"), new Answer(403, "{\"message\":\"rate limit\"}"))) {
            answers.add(failed);
            assertThrows(GitHubUnavailable.class, () -> http.graphql("ghs_tok", "query", Map.of(), "read"));
        }
        answer(403, "{\"message\":\"no access ghs_tok\"}");
        var refused = assertThrows(GitHubRefused.class, () -> http.graphql("ghs_tok", "query", Map.of(), "read"));
        assertFalse(refused.getMessage().contains("ghs_tok"));
    }

    @Test
    void graphqlOfGitHubEnterpriseServerIsBesideItsRestApi() {
        var json = JsonMapper.builder().build();
        assertEquals(
                "https://github.example.com/api/graphql",
                new GitHubHttp(
                                "https://github.example.com/api/v3/",
                                HttpClient.newHttpClient(),
                                json,
                                Duration.ofSeconds(1),
                                "test")
                        .graphqlUrl());
        assertEquals(
                "https://api.github.com/graphql",
                new GitHubHttp("https://api.github.com", HttpClient.newHttpClient(), json, Duration.ofSeconds(1), "t")
                        .graphqlUrl());
    }
}
