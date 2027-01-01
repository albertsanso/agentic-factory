package dev.asf.issuetracking.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.asf.issuetracking.core.TrackerRefused;
import dev.asf.issuetracking.core.TrackerUnavailable;
import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.issuetracking.core.domain.port.IssueTracker.ListedIssue;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GitHubIssueTrackerTest {

    private static final TrackedRepository REPOSITORY = new TrackedRepository("demo", "acme/demo", "factory", 5);

    private record Answer(int status, String body, String etag) {

        Answer(int status, String body) {
            this(status, body, null);
        }
    }

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private Function<HttpExchange, Answer> fake;
    private boolean permitted = true;
    private HttpServer server;
    private GitHubIssueTracker tracker;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        var keys = KeyPairGenerator.getInstance("RSA");
        keys.initialize(2048);
        tracker = GitHubIssueTracker.create(
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "4242",
                keys.generateKeyPair().getPrivate(),
                Clock.systemUTC());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        var path = exchange.getRequestURI().toString();
        requests.add(exchange.getRequestMethod() + " " + path);
        Answer answer;
        if (path.equals("/app")) {
            answer = new Answer(200, "{\"slug\":\"factory\"}");
        } else if (path.endsWith("/installation")) {
            answer = new Answer(200, "{\"id\":7}");
        } else if (path.endsWith("/access_tokens")) {
            answer = permitted
                    ? new Answer(201, "{\"token\":\"ghs_tok\",\"expires_at\":\"" + Instant.now().plusSeconds(3600) + "\"}")
                    : new Answer(422, "{}");
        } else {
            answer = fake.apply(exchange);
        }
        if (answer.etag() != null) {
            exchange.getResponseHeaders().add("ETag", answer.etag());
        }
        var bytes = answer.body().getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(answer.status(), answer.status() == 304 ? -1 : bytes.length);
        if (answer.status() != 304) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    private static String issues(int from, int to) {
        return IntStream.range(from, to)
                .mapToObj(n -> "{\"number\":" + n + ",\"updated_at\":\"2026-01-01T00:00:00Z\"}")
                .collect(Collectors.joining(",", "[", "]"));
    }

    @Test
    void theListHasEveryPageAndNoPullRequests() {
        fake = exchange -> exchange.getRequestURI().getQuery().endsWith("page=1")
                ? new Answer(200, issues(1, 101))
                : new Answer(200, "[{\"number\":101,\"updated_at\":\"2026-01-01T00:00:00Z\"},"
                        + "{\"number\":102,\"updated_at\":\"2026-01-01T00:00:00Z\",\"pull_request\":{}}]");

        var listed = tracker.labelled(REPOSITORY);

        assertEquals(101, listed.size());
        assertEquals(101, listed.getLast().number());
    }

    @Test
    void anUnchangedListIsAskedForWithItsTag() {
        var calls = new ArrayList<String>();
        fake = exchange -> {
            var tag = exchange.getRequestHeaders().getFirst("If-None-Match");
            calls.add(String.valueOf(tag));
            return tag == null ? new Answer(200, issues(1, 2), "\"v1\"") : new Answer(304, "");
        };

        assertEquals(tracker.labelled(REPOSITORY), tracker.labelled(REPOSITORY));
        assertEquals(List.of("null", "\"v1\""), calls);
    }

    private static final String ISSUE = """
            {"data":{"repository":{"issue":{
              "url":"https://github.com/acme/demo/issues/3","title":"T","body":"B","state":"OPEN",
              "lastEditedAt":"2026-01-01T00:00:00Z",
              "labels":{"nodes":[{"name":"Factory"}]},
              "timelineItems":{"nodes":[
                {"__typename":"LabeledEvent","id":"first","createdAt":"2026-01-02T00:00:00Z",
                 "label":{"name":"factory"},"actor":{"login":"ann","databaseId":1}},
                {"__typename":"RenamedTitleEvent","createdAt":"2026-01-03T00:00:00Z"},
                {"__typename":"LabeledEvent","id":"second","createdAt":"2026-01-04T00:00:00Z",
                 "label":{"name":"factory"},"actor":{"login":"bob","databaseId":2}},
                {"__typename":"LabeledEvent","id":"other","createdAt":"2026-01-05T00:00:00Z",
                 "label":{"name":"bug"},"actor":{"login":"eve","databaseId":3}}
              ]}}}}}
            """;

    @Test
    void theLatestSettingOfTheLabelCountsAndARenameIsAChange() {
        fake = exchange -> new Answer(200, ISSUE);

        var issue = tracker.readNow(REPOSITORY, 3).orElseThrow();

        assertEquals("second", issue.label().id());
        assertEquals("bob", issue.label().by().login());
        assertEquals(Instant.parse("2026-01-03T00:00:00Z"), issue.changedAt());
        assertTrue(issue.open() && issue.labelled());
    }

    @Test
    void anIssueIsReadAgainOnlyWhenItChanged() {
        fake = exchange -> new Answer(200, ISSUE);
        var listed = new ListedIssue(3, Instant.EPOCH);

        tracker.read(REPOSITORY, listed);
        tracker.read(REPOSITORY, listed);
        tracker.read(REPOSITORY, new ListedIssue(3, Instant.EPOCH.plusSeconds(1)));

        assertEquals(2, requests.stream().filter(request -> request.equals("POST /graphql")).count());
    }

    @Test
    void commentsAfterOneSayWhoWroteThemAndWhetherTheyWereEdited() {
        fake = exchange -> new Answer(200, """
                {"data":{"repository":{"issue":{"comments":{"nodes":[
                  {"databaseId":1,"body":"old","lastEditedAt":null,"author":{"login":"ann","databaseId":1}},
                  {"databaseId":5,"body":"new","lastEditedAt":"2026-01-01T00:00:00Z",
                   "author":{"login":"ann","databaseId":1}},
                  {"databaseId":6,"body":"mine","lastEditedAt":null,"author":{"login":"factory","databaseId":9}}
                ]}}}}}
                """);

        var comments = tracker.commentsAfter(REPOSITORY, 3, 1);

        assertEquals(2, comments.size());
        assertTrue(comments.getFirst().edited());
        assertFalse(comments.getFirst().own());
        assertTrue(comments.getLast().own());
    }

    @Test
    void theOwnCommentWithAMarkerIsFound() {
        fake = exchange -> new Answer(200, "[{\"id\":4,\"body\":\"<!-- m -->\",\"user\":{\"login\":\"eve\"}},"
                + "{\"id\":5,\"body\":\"<!-- m -->\",\"user\":{\"login\":\"factory[bot]\"}}]");

        assertEquals(5L, tracker.findOwn(REPOSITORY, 3, "<!-- m -->").orElseThrow());
        assertTrue(tracker.findOwn(REPOSITORY, 3, "<!-- n -->").isEmpty());
    }

    @Test
    void commentsAreWrittenOnePerSecond() {
        fake = exchange -> new Answer(
                "POST".equals(exchange.getRequestMethod()) ? 201 : 200, "{\"id\":11}");
        var started = System.nanoTime();

        assertEquals(11, tracker.post(REPOSITORY, 3, "a"));
        tracker.edit(REPOSITORY, 3, 11, "b");

        assertTrue(Duration.ofNanos(System.nanoTime() - started).compareTo(Duration.ofMillis(900)) > 0);
    }

    @Test
    void aGoneOrLockedIssueIsRefusedAndAnOutageIsNot() {
        for (var status : List.of(301, 403, 404, 410)) {
            fake = exchange -> new Answer(status, "{}");
            assertThrows(TrackerRefused.class, () -> tracker.post(REPOSITORY, 3, "a"), "HTTP " + status);
        }
        fake = exchange -> new Answer(502, "{}");
        assertThrows(TrackerUnavailable.class, () -> tracker.post(REPOSITORY, 3, "a"));
    }

    @Test
    void nothingIsPostedOrChangedInALockedIssue() {
        fake = exchange -> new Answer(200, "{\"locked\":true}");

        assertThrows(TrackerRefused.class, () -> tracker.post(REPOSITORY, 3, "a"));
        assertThrows(TrackerRefused.class, () -> tracker.edit(REPOSITORY, 3, 11, "b"));
        assertTrue(requests.stream().noneMatch(request -> request.contains("/comments")));
    }

    @Test
    void aMissingRightIsLoggedOnceForARepository() {
        permitted = false;
        var warnings = new ArrayList<String>();
        var handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        var logger = Logger.getLogger(GitHubIssueTracker.class.getName());
        logger.addHandler(handler);
        try {
            assertThrows(TrackerUnavailable.class, () -> tracker.labelled(REPOSITORY));
            assertThrows(TrackerUnavailable.class, () -> tracker.labelled(REPOSITORY));
        } finally {
            logger.removeHandler(handler);
        }

        assertEquals(1, warnings.size());
        assertTrue(warnings.getFirst().contains("Issues"));
    }
}
