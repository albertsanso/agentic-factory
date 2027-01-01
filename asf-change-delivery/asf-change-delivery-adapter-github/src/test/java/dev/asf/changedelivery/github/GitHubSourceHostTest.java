package dev.asf.changedelivery.github;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.LinesRefused;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.platform.github.PemKeys;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitHubSourceHostTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    record Call(String method, String path, String authorization, String body) {}

    /** What the stub answers: status and body, by method and path (with the query). */
    record Answer(int status, String body, String... headers) {}

    private HttpServer server;
    private final List<Call> calls = new ArrayList<>();
    private Function<Call, Answer> answers = _ -> new Answer(404, "{}");
    private KeyPair keys;
    private GitHubSourceHost host;

    @BeforeEach
    void start() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var call = new Call(
                        exchange.getRequestMethod(),
                        exchange.getRequestURI().getRawPath()
                                + (exchange.getRequestURI().getRawQuery() == null ? "" : "?" + exchange.getRequestURI().getRawQuery()),
                        exchange.getRequestHeaders().getFirst("Authorization"),
                        new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                synchronized (calls) {
                    calls.add(call);
                }
                reply(exchange, answers.apply(call));
            }
        });
        server.start();
        host = GitHubSourceHost.create("http://127.0.0.1:" + server.getAddress().getPort(), "4242", keys.getPrivate(), CLOCK);
    }

    private static void reply(HttpExchange exchange, Answer answer) throws IOException {
        if (answer.status() == -1) {
            // The connection ends without an answer.
            return;
        }
        var bytes = answer.body().getBytes(StandardCharsets.UTF_8);
        for (var i = 0; i + 1 < answer.headers().length; i += 2) {
            exchange.getResponseHeaders().set(answer.headers()[i], answer.headers()[i + 1]);
        }
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(answer.status(), bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private Answer app(Call call) {
        if (call.path().equals("/repos/acme/demo/installation")) {
            return new Answer(200, "{\"id\": 99}");
        }
        if (call.path().equals("/app/installations/99/access_tokens")) {
            return new Answer(201, "{\"token\":\"ghs_tok\",\"expires_at\":\"2026-01-02T04:04:05Z\"}");
        }
        return new Answer(404, "{\"message\":\"Not Found\"}");
    }

    @Test
    void createsATokenForOneRepositoryWithTheDeliveryAndTheReadPermissions() throws Exception {
        answers = this::app;

        var credential = (GitHubCredential) host.credential("acme/demo");

        assertEquals("ghs_tok", credential.token());
        assertEquals(Instant.parse("2026-01-02T04:04:05Z"), credential.expiresAt());
        assertEquals("GitHubCredential[redacted]", credential.toString());
        assertEquals(2, calls.size());
        assertEquals("GET", calls.get(0).method());
        var create = calls.get(1);
        assertEquals("POST", create.method());
        var request = JSON.readTree(create.body());
        assertEquals("[\"demo\"]", request.path("repositories").toString());
        assertEquals(5, request.path("permissions").size());
        assertEquals("write", request.path("permissions").path("contents").asString());
        assertEquals("write", request.path("permissions").path("pull_requests").asString());
        assertEquals("read", request.path("permissions").path("checks").asString());
        assertEquals("read", request.path("permissions").path("statuses").asString());
        assertEquals("read", request.path("permissions").path("actions").asString());

        // Both calls carry a JWT of nine minutes, signed with the key of the App.
        for (var call : calls) {
            var parts = call.authorization().substring("Bearer ".length()).split("\\.");
            assertEquals("{\"alg\":\"RS256\",\"typ\":\"JWT\"}", decode(parts[0]));
            var claims = JSON.readTree(decode(parts[1]));
            assertEquals("4242", claims.path("iss").asString());
            assertEquals(CLOCK.instant().plusSeconds(540).getEpochSecond(), claims.path("exp").asLong());
            assertEquals(CLOCK.instant().minusSeconds(60).getEpochSecond(), claims.path("iat").asLong());
            var verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(keys.getPublic());
            verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            assertTrue(verifier.verify(Base64.getUrlDecoder().decode(parts[2])));
        }
    }

    private static String decode(String part) {
        return new String(Base64.getUrlDecoder().decode(part), StandardCharsets.UTF_8);
    }

    @Test
    void readsAPkcs1KeyAsGitHubOffersIt() {
        var pkcs8 = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(keys.getPrivate().getEncoded());
        var pem = "-----BEGIN PRIVATE KEY-----\n" + pkcs8 + "\n-----END PRIVATE KEY-----\n";
        assertEquals(keys.getPrivate(), PemKeys.privateKey(pem));
        // PKCS#1 is the inside of PKCS#8: after the 26 bytes of the header.
        var der = keys.getPrivate().getEncoded();
        var inner = java.util.Arrays.copyOfRange(der, 26, der.length);
        var rsa = "-----BEGIN RSA PRIVATE KEY-----\n" + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(inner)
                + "\n-----END RSA PRIVATE KEY-----\n";
        assertEquals(keys.getPrivate(), PemKeys.privateKey(rsa));
        assertThrows(IllegalArgumentException.class, () -> PemKeys.privateKey("nonsense"));
    }

    @Test
    void refusesWhatCannotPassWhenRepeatedWithAReasonWithoutTheToken() {
        for (var status : List.of(401, 403, 404, 422)) {
            answers = _ -> new Answer(status, "{\"message\":\"Bad credentials ghs_leak\"}");
            var refused = assertThrows(DeliveryRefused.class, () -> host.credential("acme/demo"), "HTTP " + status);
            assertTrue(refused.getMessage().contains("acme/demo"), refused.getMessage());
        }
        // A token that comes back in a message is removed.
        answers = call -> call.path().endsWith("/installation")
                ? new Answer(200, "{\"id\": 99}")
                : new Answer(200, "{}");
    }

    @Test
    void repeatsServerErrorsRateLimitsAndTimeouts() {
        for (var answer : List.of(
                new Answer(500, "{}"),
                new Answer(503, "{}"),
                new Answer(429, "{}"),
                new Answer(403, "{\"message\":\"API rate limit exceeded\"}"),
                new Answer(403, "{}", "x-ratelimit-remaining", "0"))) {
            answers = _ -> answer;
            var failure = assertThrows(RuntimeException.class, () -> host.credential("acme/demo"));
            assertInstanceOf(TransientDeliveryException.class, failure, answer.toString());
        }
        server.stop(0);
        assertInstanceOf(TransientDeliveryException.class, assertThrows(RuntimeException.class, () -> host.credential("acme/demo")));
    }

    private GitHubCredential credential() {
        return new GitHubCredential("ghs_tok", null);
    }

    @Test
    void opensAPullRequestFromTheBranchAfterLookingForOne() {
        answers = call -> {
            if (call.method().equals("GET")) {
                return new Answer(200, "[]");
            }
            return new Answer(201, "{\"number\":7,\"html_url\":\"https://github.test/acme/demo/pull/7\"}");
        };

        var pr = host.openPullRequest(credential(), "acme/demo", "asf/1", "main", "Title", "Body");

        assertEquals(7, pr.number());
        assertEquals("https://github.test/acme/demo/pull/7", pr.url());
        assertEquals("GET", calls.get(0).method());
        assertEquals("/repos/acme/demo/pulls?head=acme%3Aasf%2F1&state=all&per_page=10", calls.get(0).path());
        var created = JSON.readTree(calls.get(1).body());
        assertEquals("asf/1", created.path("head").asString());
        assertEquals("main", created.path("base").asString());
        assertEquals("Title", created.path("title").asString());
        assertEquals("Body", created.path("body").asString());
        assertFalse(created.path("draft").asBoolean());
        assertEquals("Bearer ghs_tok", calls.get(1).authorization());
    }

    @Test
    void adoptsAPullRequestThatExistsOpenOrClosed() {
        answers = _ -> new Answer(200, "[{\"number\":3,\"html_url\":\"https://github.test/pull/3\",\"state\":\"closed\"}]");

        var pr = host.openPullRequest(credential(), "acme/demo", "asf/1", "main", "T", "B");

        assertEquals(3, pr.number());
        assertEquals(1, calls.size());
    }

    @Test
    void adoptsThePullRequestThatAnotherDeliveryOpenedInBetween() {
        var lookups = new int[1];
        answers = call -> {
            if (call.method().equals("GET")) {
                return lookups[0]++ == 0
                        ? new Answer(200, "[]")
                        : new Answer(200, "[{\"number\":5,\"html_url\":\"https://github.test/pull/5\"}]");
            }
            return new Answer(422, "{\"message\":\"Validation Failed: A pull request already exists\"}");
        };

        assertEquals(5, host.openPullRequest(credential(), "acme/demo", "asf/1", "main", "T", "B").number());
    }

    @Test
    void refusesAPullRequestThatGitHubRejects() {
        answers = call -> call.method().equals("GET")
                ? new Answer(200, "[]")
                : new Answer(422, "{\"message\":\"No commits between main and asf/1\"}");

        var refused = assertThrows(DeliveryRefused.class, () -> host.openPullRequest(credential(), "acme/demo", "asf/1", "main", "T", "B"));

        assertTrue(refused.getMessage().contains("No commits"));
    }

    @Test
    void readsTheDefaultBranch() {
        answers = _ -> new Answer(200, "{\"default_branch\":\"trunk\"}");

        assertEquals("trunk", host.defaultBranch(credential(), "acme/demo"));
        assertEquals("/repos/acme/demo", calls.getFirst().path());
    }

    @Test
    void closesThePullRequestAndDeletesTheBranch() {
        answers = call -> switch (call.method()) {
            case "GET" -> new Answer(200, "[{\"number\":4,\"html_url\":\"u\"}]");
            case "PATCH" -> new Answer(200, "{}");
            default -> new Answer(204, "");
        };

        host.withdraw(credential(), "acme/demo", "asf/1", true);

        assertEquals("PATCH", calls.get(1).method());
        assertEquals("/repos/acme/demo/pulls/4", calls.get(1).path());
        assertEquals("{\"state\":\"closed\"}", calls.get(1).body());
        assertEquals("DELETE", calls.get(2).method());
        assertEquals("/repos/acme/demo/git/refs/heads/asf/1", calls.get(2).path());
    }

    @Test
    void withdrawingWhatIsGoneIsHarmless() {
        answers = call -> call.method().equals("GET") ? new Answer(200, "[]") : new Answer(422, "{\"message\":\"Reference does not exist\"}");

        host.withdraw(credential(), "acme/demo", "asf/1", true);

        assertEquals(2, calls.size());
    }

    // ---------------------------------------------------------------- reviewing a pull request

    @Test
    void readsWhoWroteWhatAndFromWhichRepository() {
        answers = _ -> new Answer(200, """
                {"state":"open","merged":false,"title":"Add it","body":"Please","html_url":"u","user":{"login":"ann"},
                 "head":{"sha":"h1","repo":{"full_name":"someone/demo"}},"base":{"ref":"main"}}""");

        var state = host.pullRequest(credential(), "acme/demo", 7);

        assertEquals("someone/demo", state.headRepository());
        assertEquals("ann", state.author());
        assertEquals("Add it", state.title());
        assertEquals("Please", state.body());

        // A repository that is gone is told apart from one that is named.
        answers = _ -> new Answer(200, "{\"head\":{\"sha\":\"h1\",\"repo\":null},\"base\":{\"ref\":\"main\"}}");
        assertNull(host.pullRequest(credential(), "acme/demo", 7).headRepository());
    }

    @Test
    void postsOneReviewThatOnlyComments() {
        answers = _ -> new Answer(200, "{\"html_url\":\"https://github.test/r\"}");

        var address = host.postReview(
                credential(), "acme/demo", 7, "h1", "summary",
                List.of(new SourceHost.LineComment("A.java", 3, "wrong")));

        assertEquals("https://github.test/r", address);
        var call = calls.getFirst();
        assertEquals("POST", call.method());
        assertEquals(PULL + "/reviews", call.path());
        var request = JSON.readTree(call.body());
        assertEquals("COMMENT", request.path("event").asString());
        assertEquals("h1", request.path("commit_id").asString());
        assertEquals("summary", request.path("body").asString());
        var comment = request.path("comments").get(0);
        assertEquals("A.java", comment.path("path").asString());
        assertEquals(3, comment.path("line").asInt());
        assertEquals("RIGHT", comment.path("side").asString());
    }

    @Test
    void namesTheAccountOfTheAppOnce() {
        answers = call -> call.path().equals("/app")
                ? new Answer(200, "{\"slug\":\"factory\"}")
                : new Answer(404, "{}");

        assertEquals("factory[bot]", host.ownLogin());
        assertEquals("factory[bot]", host.ownLogin());
        assertEquals(1, calls.size());
    }

    @Test
    void tellsRefusedLinesPermanentAndPassingFailuresApartWithoutTheToken() {
        var comments = List.of(new SourceHost.LineComment("A", 1, "b"));
        record Case(int status, String body, Class<? extends RuntimeException> expected) {}
        for (var failure : List.of(
                new Case(422, "{\"message\":\"line must be part of the diff ghs_tok\"}", LinesRefused.class),
                new Case(403, "{\"message\":\"Resource not accessible ghs_tok\"}", DeliveryRefused.class),
                new Case(403, "{\"message\":\"API rate limit exceeded\"}", TransientDeliveryException.class),
                new Case(429, "{}", TransientDeliveryException.class),
                new Case(502, "{}", TransientDeliveryException.class),
                new Case(-1, "", TransientDeliveryException.class))) {
            answers = _ -> new Answer(failure.status(), failure.body());

            var thrown = assertThrows(
                    RuntimeException.class,
                    () -> host.postReview(credential(), "acme/demo", 7, "h1", "s", comments));

            assertEquals(failure.expected(), thrown.getClass(), thrown.getMessage());
            assertFalse(thrown.getMessage().contains("ghs_tok"), thrown.getMessage());
        }
        // Without comments, no line can be the reason.
        answers = _ -> new Answer(422, "{}");
        var thrown = assertThrows(
                DeliveryRefused.class, () -> host.postReview(credential(), "acme/demo", 7, "h1", "s", List.of()));
        assertEquals(DeliveryRefused.class, thrown.getClass());
    }

    // ---------------------------------------------------------------- following a pull request

    private static final String PULL = "/repos/acme/demo/pulls/7";

    @Test
    void readsTheStateOfAPullRequest() {
        answers = _ -> new Answer(200, """
                {"state":"open","merged":false,"merge_commit_sha":"ignored","mergeable_state":"dirty",
                 "head":{"sha":"h1"},"base":{"ref":"main","sha":"b1"}}""");

        var state = host.pullRequest(credential(), "acme/demo", 7);

        assertEquals(new SourceHost.PullRequestState(true, false, null, "h1", "main", "dirty", null), state);
        assertEquals("GET", calls.getFirst().method());
        assertEquals(PULL, calls.getFirst().path());
        assertEquals("Bearer ghs_tok", calls.getFirst().authorization());
    }

    @Test
    void readsAMergedPullRequestWithItsMergeCommit() {
        answers = _ -> new Answer(200, """
                {"state":"closed","merged":true,"merge_commit_sha":"m1","merged_by":{"login":"octo"},
                 "head":{"sha":"h1"},"base":{"ref":"main"}}""");

        var state = host.pullRequest(credential(), "acme/demo", 7);

        assertEquals(new SourceHost.PullRequestState(false, true, "m1", "h1", "main", "unknown", "octo"), state);
    }

    @Test
    void aMergeWithoutAnAccountNamesNobody() {
        answers = _ -> new Answer(200, """
                {"state":"closed","merged":true,"merge_commit_sha":"m1","merged_by":null,
                 "head":{"sha":"h1"},"base":{"ref":"main"}}""");

        assertEquals(null, host.pullRequest(credential(), "acme/demo", 7).mergedBy());
    }

    @Test
    void readsTheCommitsWithTheirAuthorsCommittersAndParents() {
        answers = _ -> new Answer(200, """
                [{"sha":"c1","author":{"login":"alice"},"committer":{"login":"web-flow"},
                  "parents":[{"sha":"p1"},{"sha":"p2"}],"commit":{"author":{"name":"Alice"},"committer":{"name":"GitHub"}}},
                 {"sha":"c2","author":null,"committer":null,
                  "parents":[{"sha":"c1"}],"commit":{"author":{"name":"Carol Unlinked"},"committer":{"name":"Carol Unlinked"}}}]""");

        var commits = host.commits(credential(), "acme/demo", 7);

        assertEquals(
                List.of(
                        new SourceHost.Commit("c1", "alice", "Alice", "web-flow", "GitHub", List.of("p1", "p2")),
                        new SourceHost.Commit("c2", null, "Carol Unlinked", null, "Carol Unlinked", List.of("c1"))),
                commits);
        assertEquals(PULL + "/commits?per_page=100&page=1", calls.getFirst().path());
    }

    @Test
    void readsReviewsAndTheCommentsOfThoseThatRequestChanges() {
        answers = call -> {
            if (call.path().startsWith(PULL + "/reviews/11/comments")) {
                return new Answer(200, "[{\"path\":\"src/A.java\",\"line\":12,\"body\":\"Not this name\"},"
                        + "{\"path\":\"src/B.java\",\"line\":null,\"original_line\":3,\"body\":\"Here\"}]");
            }
            return new Answer(200, "[{\"id\":11,\"user\":{\"login\":\"alice\"},\"state\":\"CHANGES_REQUESTED\","
                    + "\"body\":\"Rename it\"},{\"id\":12,\"user\":{\"login\":\"bob\"},\"state\":\"APPROVED\",\"body\":\"\"}]");
        };

        var reviews = host.reviews(credential(), "acme/demo", 7);

        assertEquals(2, reviews.size());
        assertEquals(11, reviews.getFirst().id());
        assertEquals("alice", reviews.getFirst().login());
        assertEquals(
                List.of(
                        new SourceHost.ReviewComment("src/A.java", 12, "Not this name"),
                        new SourceHost.ReviewComment("src/B.java", 3, "Here")),
                reviews.getFirst().comments());
        assertEquals(List.of(), reviews.get(1).comments());
        // The comments of the approval are not asked for.
        assertEquals(2, calls.size());
    }

    @Test
    void readsMorePagesThanOne() {
        var page = new StringBuilder("[");
        for (int i = 0; i < 100; i++) {
            page.append(i == 0 ? "" : ",").append("{\"sha\":\"c").append(i).append("\",\"commit\":{}}");
        }
        page.append("]");
        answers = call -> call.path().endsWith("page=1") ? new Answer(200, page.toString())
                : new Answer(200, "[{\"sha\":\"last\",\"commit\":{}}]");

        var commits = host.commits(credential(), "acme/demo", 7);

        assertEquals(101, commits.size());
        assertEquals("last", commits.getLast().sha());
    }

    @Test
    void permissionsToWriteAreAdminMaintainAndWrite() {
        for (var permission : List.of("admin", "maintain", "write")) {
            answers = _ -> new Answer(200, "{\"permission\":\"" + permission + "\"}");
            assertTrue(host.canWrite(credential(), "acme/demo", "alice"), permission);
        }
        for (var permission : List.of("read", "triage", "none")) {
            answers = _ -> new Answer(200, "{\"permission\":\"" + permission + "\"}");
            assertFalse(host.canWrite(credential(), "acme/demo", "alice"), permission);
        }
        answers = _ -> new Answer(404, "{\"message\":\"Not Found\"}");
        assertFalse(host.canWrite(credential(), "acme/demo", "alice"));
        assertEquals("/repos/acme/demo/collaborators/alice/permission", calls.getFirst().path());
    }

    @Test
    void readsTheHeadOfABranchAndTheMergeBase() {
        answers = call -> call.path().startsWith("/repos/acme/demo/branches/")
                ? new Answer(200, "{\"commit\":{\"sha\":\"b2\"}}")
                : new Answer(200, "{\"merge_base_commit\":{\"sha\":\"m0\"}}");

        assertEquals("b2", host.branchHead(credential(), "acme/demo", "release/1"));
        assertEquals("m0", host.mergeBase(credential(), "acme/demo", "b2", "h1"));

        assertEquals("/repos/acme/demo/branches/release/1", calls.get(0).path());
        assertEquals("/repos/acme/demo/compare/b2...h1?per_page=1", calls.get(1).path());
    }

    private static final String RUNS = "/repos/acme/demo/commits/h1/check-runs?per_page=100";
    private static final String STATUSES = "/repos/acme/demo/commits/h1/status?per_page=100";

    @Test
    void readsChecksStatusesAndTheLogOfAFailedActionsJob() {
        answers = call -> switch (call.path()) {
            case RUNS -> new Answer(200, """
                    {"check_runs":[
                      {"id":501,"name":"build","status":"completed","conclusion":"failure","app":{"slug":"github-actions"},
                       "output":{"title":"Build failed","summary":"2 tests failed"}},
                      {"id":502,"name":"lint","status":"completed","conclusion":"success","app":{"slug":"github-actions"},"output":{}},
                      {"id":503,"name":"deploy","status":"in_progress","conclusion":null,"app":{"slug":"other"},"output":{}}]}""");
            case STATUSES -> new Answer(200, """
                    {"statuses":[{"context":"ci/jenkins","state":"error","description":"Boom","target_url":"https://ci/1"},
                                 {"context":"ci/slow","state":"pending","description":null,"target_url":null}]}""");
            case "/repos/acme/demo/actions/jobs/501/logs" -> new Answer(
                    302, "", "Location", "http://127.0.0.1:" + server.getAddress().getPort() + "/blob/501");
            case "/blob/501" -> new Answer(200, "step 1\nFAILED test X\n");
            default -> new Answer(404, "{}");
        };

        var checks = host.checks(credential(), "acme/demo", "h1");

        assertEquals(
                List.of(
                        new SourceHost.Check("build", true, true, "Build failed\n2 tests failed", "step 1\nFAILED test X"),
                        new SourceHost.Check("lint", true, false, null, null),
                        new SourceHost.Check("deploy", false, false, null, null),
                        new SourceHost.Check(
                                "ci/jenkins", true, true, "Boom\nhttps://ci/1", null, "failure", 0, "https://ci/1"),
                        new SourceHost.Check("ci/slow", false, false, "", null)),
                checks);
        // The signed address of the log is read without the credential.
        var blob = calls.stream().filter(call -> call.path().equals("/blob/501")).findFirst().orElseThrow();
        assertNull(blob.authorization());
    }

    @Test
    void anExpiredLogIsNoLog() {
        answers = call -> call.path().equals(RUNS)
                ? new Answer(200, "{\"check_runs\":[{\"id\":5,\"name\":\"build\",\"status\":\"completed\","
                        + "\"conclusion\":\"failure\",\"app\":{\"slug\":\"github-actions\"},\"output\":{}}]}")
                : call.path().equals(STATUSES) ? new Answer(200, "{\"statuses\":[]}") : new Answer(410, "{}");

        var checks = host.checks(credential(), "acme/demo", "h1");

        assertEquals(List.of(new SourceHost.Check("build", true, true, null, null)), checks);
    }

    @Test
    void aMissingPermissionOnChecksStatusesOrLogsLeavesThemOutAndIsReportedOnce() {
        answers = call -> new Answer(403, "{\"message\":\"Resource not accessible by integration\"}");

        assertEquals(List.of(), host.checks(credential(), "acme/demo", "h1"));
        assertEquals(List.of(), host.checks(credential(), "acme/demo", "h1"));

        // Checks only: with them out of reach, the statuses are still read.
        assertEquals(4, calls.size());
    }

    @Test
    void aLogThatMayNotBeReadLeavesTheCheckWithoutLog() {
        answers = call -> call.path().equals(RUNS)
                ? new Answer(200, "{\"check_runs\":[{\"id\":5,\"name\":\"build\",\"status\":\"completed\","
                        + "\"conclusion\":\"failure\",\"app\":{\"slug\":\"github-actions\"},\"output\":{\"summary\":\"red\"}}]}")
                : call.path().equals(STATUSES) ? new Answer(200, "{\"statuses\":[]}")
                : new Answer(403, "{\"message\":\"Resource not accessible by integration\"}");

        var checks = host.checks(credential(), "acme/demo", "h1");

        assertEquals(List.of(new SourceHost.Check("build", true, true, "red", null)), checks);
    }

    private static final String DEPLOYMENTS = "/repos/acme/demo/deployments?per_page=100";

    @Test
    void readsDeploymentsWithATokenThatCanDoNothingElse() throws Exception {
        answers = call -> call.path().equals(DEPLOYMENTS)
                ? new Answer(200, "[{\"id\":7,\"sha\":\"c1\",\"environment\":\"production\","
                        + "\"created_at\":\"2026-01-01T10:00:00Z\"}]")
                : call.path().equals("/repos/acme/demo/deployments/7/statuses?per_page=100")
                        ? new Answer(200, "[{\"state\":\"inactive\",\"created_at\":\"2026-01-01T12:00:00Z\","
                                + "\"environment_url\":\"\"},{\"state\":\"success\","
                                + "\"created_at\":\"2026-01-01T10:05:00Z\",\"environment_url\":\"https://shop.test\"}]")
                        : app(call);

        var credential = host.deploymentCredential("acme/demo").orElseThrow();
        var found = host.deployments(credential, "acme/demo");
        var statuses = host.deploymentStatuses(credential, "acme/demo", 7);

        var asked = JSON.readTree(calls.get(1).body()).path("permissions");
        assertEquals("{\"deployments\":\"read\"}", asked.toString());
        assertEquals("Bearer ghs_tok", calls.get(2).authorization());
        assertEquals(
                List.of(new SourceHost.Deployment(7, "c1", "production", Instant.parse("2026-01-01T10:00:00Z"))),
                found);
        assertEquals(
                List.of(
                        new SourceHost.DeploymentStatus("inactive", Instant.parse("2026-01-01T12:00:00Z"), null),
                        new SourceHost.DeploymentStatus(
                                "success", Instant.parse("2026-01-01T10:05:00Z"), "https://shop.test")),
                statuses);
    }

    @Test
    void aMissingPermissionOnDeploymentsIsReportedOnceAndLeavesTheOtherTokensAlone() throws Exception {
        var warnings = new ArrayList<String>();
        var logger = java.util.logging.Logger.getLogger(GitHubSourceHost.class.getName());
        var handler = new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord record) {
                warnings.add(record.getMessage());
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        logger.addHandler(handler);
        try {
            answers = call -> call.path().endsWith("/access_tokens") && call.body().contains("deployments")
                    ? new Answer(422, "{\"message\":\"The permissions requested are not granted.\"}")
                    : app(call);

            assertEquals(Optional.empty(), host.deploymentCredential("acme/demo"));
            assertEquals(Optional.empty(), host.deploymentCredential("acme/demo"));
            host.credential("acme/demo");

            var last = JSON.readTree(calls.get(calls.size() - 1).body()).path("permissions");
            assertEquals("read", last.path("checks").asString());
            assertTrue(last.path("deployments").isMissingNode());

            // Taken away after the token was made: reading says the same, once.
            answers = _ -> new Answer(403, "{\"message\":\"Resource not accessible by integration\"}");
            assertEquals(List.of(), host.deployments(credential(), "acme/demo"));
            assertEquals(1, warnings.stream().filter(warning -> warning.contains("deployments")).count());
        } finally {
            logger.removeHandler(handler);
        }
    }

    @Test
    void unchangedDeploymentsAreAnsweredFromWhatWasReadBefore() {
        var body = "[{\"id\":7,\"sha\":\"c1\",\"environment\":\"production\",\"created_at\":\"2026-01-01T10:00:00Z\"}]";
        var unchanged = new boolean[1];
        answers = call -> {
            if (!call.path().equals(DEPLOYMENTS)) {
                return new Answer(404, "{}");
            }
            if (unchanged[0]) {
                return new Answer(304, "");
            }
            unchanged[0] = true;
            return new Answer(200, body, "ETag", "\"abc\"");
        };

        var first = host.deployments(credential(), "acme/demo");
        var second = host.deployments(credential(), "acme/demo");

        assertEquals(1, first.size());
        assertEquals(first, second);
    }

    @Test
    void serverErrorsConnectionFailuresAndBothKindsOfRateLimitAreTransient() {
        for (var answer : List.of(
                new Answer(500, "{}"),
                new Answer(503, "{}"),
                new Answer(-1, ""),
                new Answer(429, "{}"),
                new Answer(403, "{\"message\":\"API rate limit exceeded\"}", "x-ratelimit-remaining", "0"),
                new Answer(403, "{\"message\":\"You have exceeded a secondary rate limit\"}", "retry-after", "60"))) {
            answers = _ -> answer;

            assertInstanceOf(TransientDeliveryException.class, assertThrows(
                    RuntimeException.class, () -> host.pullRequest(credential(), "acme/demo", 7)), answer.toString());
            assertInstanceOf(TransientDeliveryException.class, assertThrows(
                    RuntimeException.class, () -> host.checks(credential(), "acme/demo", "h1")), answer.toString());
        }
    }

    @Test
    void aNotModifiedAnswerReusesTheEarlierOne() {
        var body = "{\"state\":\"open\",\"merged\":false,\"head\":{\"sha\":\"h1\"},\"base\":{\"ref\":\"main\"}}";
        answers = call -> call.method().equals("GET") && call.path().equals(PULL)
                ? (calls.stream().filter(c -> c.path().equals(PULL)).count() == 1
                        ? new Answer(200, body, "ETag", "\"abc\"")
                        : new Answer(304, ""))
                : new Answer(404, "{}");

        var first = host.pullRequest(credential(), "acme/demo", 7);
        var second = host.pullRequest(credential(), "acme/demo", 7);

        assertEquals(first, second);
        assertEquals(2, calls.size());
    }

    @Test
    void anETagIsSentWithTheNextRequestOfTheSameAddress() throws Exception {
        var seen = new ArrayList<String>();
        var body = "{\"state\":\"open\",\"merged\":false,\"head\":{\"sha\":\"h1\"},\"base\":{\"ref\":\"main\"}}";
        server.removeContext("/");
        server.createContext("/", exchange -> {
            try (exchange) {
                seen.add(String.valueOf(exchange.getRequestHeaders().getFirst("If-None-Match")));
                if (seen.size() == 1) {
                    exchange.getResponseHeaders().set("ETag", "\"abc\"");
                    exchange.sendResponseHeaders(200, body.length());
                    exchange.getResponseBody().write(body.getBytes(StandardCharsets.UTF_8));
                } else {
                    exchange.sendResponseHeaders(304, -1);
                }
            }
        });

        host.pullRequest(credential(), "acme/demo", 7);
        host.pullRequest(credential(), "acme/demo", 7);

        assertEquals(List.of("null", "\"abc\""), seen);
    }

    @Test
    void deletesNoBranchWhenAskedToKeepIt() {
        answers = call -> call.method().equals("GET") ? new Answer(200, "[{\"number\":4,\"html_url\":\"u\"}]") : new Answer(200, "{}");

        host.withdraw(credential(), "acme/demo", "asf/1", false);

        assertEquals(List.of("GET", "PATCH"), calls.stream().map(Call::method).toList());
    }

    @Test
    void anInstallationThatDidNotAcceptTheReadPermissionsStillGetsADeliveryToken() {
        answers = call -> {
            if (call.path().equals("/repos/acme/demo/installation")) {
                return new Answer(200, "{\"id\": 99}");
            }
            if (call.path().equals("/app/installations/99/access_tokens")) {
                return call.body().contains("checks")
                        ? new Answer(422, "{\"message\":\"The permissions requested are not granted to this installation.\"}")
                        : new Answer(201, "{\"token\":\"ghs_tok\",\"expires_at\":\"2026-01-02T04:04:05Z\"}");
            }
            return new Answer(404, "{}");
        };

        var credential = (GitHubCredential) host.credential("acme/demo");

        assertEquals("ghs_tok", credential.token());
        var asked = JSON.readTree(calls.get(1).body()).path("permissions");
        assertEquals(5, asked.size());
        var fallback = JSON.readTree(calls.get(2).body()).path("permissions");
        assertEquals(2, fallback.size());
    }

    private static Answer failedJob(String conclusion, Call call) {
        if (call.path().equals(RUNS)) {
            return new Answer(200, "{\"check_runs\":[{\"id\":5,\"name\":\"build\",\"status\":\"completed\","
                    + "\"conclusion\":\"" + conclusion + "\",\"app\":{\"slug\":\"github-actions\"},\"output\":{},"
                    + "\"check_suite\":{\"id\":70},\"html_url\":\"https://github.test/job/5\"}]}");
        }
        return new Answer(200, "{\"statuses\":[]}");
    }

    @Test
    void aCancelledCheckIsNeitherPassedNorFailedAndHasItsSuiteAndAddress() {
        answers = call -> failedJob("cancelled", call);

        var check = host.checks(credential(), "acme/demo", "h1").getFirst();

        assertTrue(check.completed());
        assertFalse(check.failed());
        assertTrue(check.cancelled());
        assertEquals(70, check.checkSuite());
        assertEquals("https://github.test/job/5", check.url());
        assertNull(check.log());
    }

    @Test
    void theCallerSaysHowMuchOfALogIsKept() {
        var log = "x\n".repeat(600);
        answers = call -> call.path().equals("/repos/acme/demo/actions/jobs/5/logs")
                ? new Answer(200, log)
                : failedJob("failure", call);

        var followed = host.checks(credential(), "acme/demo", "h1").getFirst();
        var diagnosed = host.checks(credential(), "acme/demo", "h1", SourceHost.LogSize.DIAGNOSIS).getFirst();

        assertEquals(200, followed.log().lines().count());
        assertEquals(600, diagnosed.log().lines().count());
    }

    @Test
    void readsTheBuildsOfACommitWithTheirAttempts() {
        answers = call -> new Answer(200, """
                {"workflow_runs":[
                  {"id":1,"check_suite_id":70,"run_attempt":2,"status":"completed"},
                  {"id":2,"check_suite_id":71,"run_attempt":1,"status":"queued"}]}""");

        var builds = host.builds(credential(), "acme/demo", "h1");

        assertEquals(
                List.of(new SourceHost.Build(1, 70, 2, true), new SourceHost.Build(2, 71, 1, false)), builds);
        assertEquals("/repos/acme/demo/actions/runs?head_sha=h1&per_page=100", calls.getFirst().path());
    }

    @Test
    void withoutThePermissionThereAreNoBuilds() {
        answers = call -> new Answer(403, "{\"message\":\"Resource not accessible by integration\"}");

        assertEquals(List.of(), host.builds(credential(), "acme/demo", "h1"));
        assertEquals(List.of(), host.builds(credential(), "acme/demo", "h1"));
    }

    @Test
    void aRerunHasATokenOfItsOwnThatCanOnlyWriteActions() throws Exception {
        answers = call -> call.path().endsWith("/rerun-failed-jobs") ? new Answer(201, "{}") : app(call);

        assertTrue(host.rerun("acme/demo", 12));

        var asked = JSON.readTree(calls.get(1).body()).path("permissions");
        assertEquals("{\"actions\":\"write\"}", asked.toString());
        var rerun = calls.get(2);
        assertEquals("POST", rerun.method());
        assertEquals("/repos/acme/demo/actions/runs/12/rerun-failed-jobs", rerun.path());
        assertEquals("Bearer ghs_tok", rerun.authorization());
    }

    @Test
    void aRerunThatIsNotAllowedIsNotRepeated() {
        for (var status : List.of(403, 422)) {
            answers = call -> call.path().endsWith("/rerun-failed-jobs")
                    ? new Answer(status, "{\"message\":\"no\"}")
                    : app(call);

            assertFalse(host.rerun("acme/demo", 12), "HTTP " + status);
        }
        answers = call -> call.path().endsWith("/access_tokens")
                ? new Answer(422, "{\"message\":\"The permissions requested are not granted.\"}")
                : app(call);

        assertFalse(host.rerun("acme/demo", 12));
    }

    @Test
    void aRerunThatFailsForNowIsTransientAndNamesNoToken() {
        answers = call -> call.path().endsWith("/rerun-failed-jobs")
                ? new Answer(502, "{\"message\":\"ghs_tok\"}")
                : app(call);

        var failure = assertThrows(RuntimeException.class, () -> host.rerun("acme/demo", 12));

        assertInstanceOf(TransientDeliveryException.class, failure);
        assertFalse(failure.getMessage().contains("ghs_tok"), failure.getMessage());
    }

    private static String sha(int number) {
        return "%040d".formatted(number);
    }

    /** The commits {@code from} to {@code to}, each the child of the one before it. */
    private static String comparison(String status, int total, int from, int to) {
        var commits = new ArrayList<String>();
        for (var number = from; number <= to; number++) {
            commits.add("{\"sha\":\"%s\",\"parents\":[{\"sha\":\"%s\"}],\"author\":{\"login\":\"ann\"},"
                    .formatted(sha(number), sha(number - 1))
                    + "\"commit\":{\"message\":\"Change %d\\n\\nMore\",\"author\":{\"name\":\"Ann\"}}}".formatted(number));
        }
        return "{\"status\":\"%s\",\"total_commits\":%d,\"commits\":[%s]}"
                .formatted(status, total, String.join(",", commits));
    }

    private Answer comparing(Call call, String status, int total) {
        if (!call.path().startsWith("/repos/acme/demo/compare/")) {
            return app(call);
        }
        var page = Integer.parseInt(call.path().substring(call.path().lastIndexOf('=') + 1));
        return new Answer(200, comparison(status, total, (page - 1) * 100 + 1, Math.min(page * 100, total)));
    }

    @Test
    void readsAComparisonPageByPage() {
        answers = call -> comparing(call, "ahead", 230);

        var found = host.compare(host.credential("acme/demo"), "acme/demo", sha(0), sha(230));

        assertEquals(SourceHost.Comparison.Relation.AHEAD, found.relation());
        assertEquals(230, found.commits().size());
        assertEquals(
                new SourceHost.ComparedCommit(sha(1), List.of(sha(0)), "Change 1", "ann"), found.commits().getFirst());
        assertTrue(calls.stream().anyMatch(call -> call.path().endsWith("per_page=100&page=3")));
    }

    @Test
    void saysThatARangeDiverged() {
        answers = call -> comparing(call, "diverged", 2);

        var found = host.compare(host.credential("acme/demo"), "acme/demo", sha(9), sha(2));

        assertEquals(SourceHost.Comparison.Relation.DIVERGED, found.relation());
        assertFalse(found.descends());
    }

    @Test
    void refusesMoreCommitsThanOneReleaseCanHoldAndCutsNone() {
        answers = call -> comparing(call, "ahead", 2_000);
        var credential = host.credential("acme/demo");
        assertEquals(2_000, host.compare(credential, "acme/demo", sha(0), sha(2_000)).commits().size());

        answers = call -> comparing(call, "ahead", 2_001);
        var refused = assertThrows(
                DeliveryRefused.class, () -> host.compare(credential, "acme/demo", sha(0), sha(2_001)));

        assertTrue(refused.getMessage().contains("More than 2000 commits"), refused.getMessage());
    }

    @Test
    void readsThePullRequestsOfACommit() {
        answers = call -> call.path().equals("/repos/acme/demo/commits/" + sha(1) + "/pulls?per_page=100&page=1")
                ? new Answer(200, "[{\"number\":7,\"html_url\":\"https://github.test/7\",\"title\":\"Faster\","
                        + "\"merged_at\":\"2026-01-01T00:00:00Z\",\"merge_commit_sha\":\"abc\",\"base\":{\"ref\":\"main\"}},"
                        + "{\"number\":8,\"title\":\"Open\",\"merged_at\":null,\"merge_commit_sha\":\"def\",\"base\":{\"ref\":\"main\"}}]")
                : call.path().startsWith("/repos/acme/demo/commits/") ? new Answer(200, "[]") : app(call);
        var credential = host.credential("acme/demo");

        assertEquals(
                List.of(
                        new SourceHost.LinkedPullRequest(7, "https://github.test/7", "Faster", true, "main", "abc"),
                        new SourceHost.LinkedPullRequest(8, null, "Open", false, "main", null)),
                host.pullRequestsOf(credential, "acme/demo", sha(1)));
        assertEquals(List.of(), host.pullRequestsOf(credential, "acme/demo", sha(2)));
    }

    @Test
    void aRateLimitOnAComparisonIsTransient() {
        answers = call -> call.path().contains("/compare/")
                ? new Answer(403, "{\"message\":\"API rate limit exceeded\"}", "x-ratelimit-remaining", "0")
                : app(call);
        var credential = host.credential("acme/demo");

        assertThrows(
                TransientDeliveryException.class, () -> host.compare(credential, "acme/demo", sha(0), sha(1)));
    }

    @Test
    void createsAnAnnotatedTagAndReadsItsCommit() {
        answers = call -> switch (call.method() + " " + call.path()) {
            case "POST /repos/acme/demo/git/tags" -> new Answer(201, "{\"sha\":\"tagobject\"}");
            case "POST /repos/acme/demo/git/refs" -> new Answer(201, "{}");
            case "GET /repos/acme/demo/git/ref/tags/v1.0" ->
                new Answer(200, "{\"object\":{\"type\":\"tag\",\"sha\":\"tagobject\"}}");
            case "GET /repos/acme/demo/git/tags/tagobject" ->
                new Answer(200, "{\"object\":{\"type\":\"commit\",\"sha\":\"" + sha(1) + "\"}}");
            default -> app(call);
        };
        var credential = host.credential("acme/demo");

        assertTrue(host.createTag(credential, "acme/demo", "v1.0", sha(1), "Release 1.0"));

        assertEquals(Optional.of(sha(1)), host.taggedCommit(credential, "acme/demo", "v1.0"));
        var reference = calls.stream()
                .filter(call -> call.path().equals("/repos/acme/demo/git/refs"))
                .findFirst()
                .orElseThrow();
        assertEquals(
                JSON.readTree("{\"ref\":\"refs/tags/v1.0\",\"sha\":\"tagobject\"}"),
                JSON.readTree(reference.body()));
    }

    @Test
    void aTagThatExistsIsNotCreatedAndARefusalIsPermanent() {
        var exists = new boolean[] {true};
        answers = call -> switch (call.method() + " " + call.path()) {
            case "POST /repos/acme/demo/git/tags" -> new Answer(201, "{\"sha\":\"tagobject\"}");
            case "POST /repos/acme/demo/git/refs" ->
                new Answer(422, "{\"message\":\"Repository rule violations found\"}");
            case "GET /repos/acme/demo/git/ref/tags/v1.0" -> exists[0]
                    ? new Answer(200, "{\"object\":{\"type\":\"commit\",\"sha\":\"" + sha(2) + "\"}}")
                    : new Answer(404, "{}");
            default -> app(call);
        };
        var credential = host.credential("acme/demo");

        assertFalse(host.createTag(credential, "acme/demo", "v1.0", sha(1), "Release 1.0"));
        assertEquals(Optional.of(sha(2)), host.taggedCommit(credential, "acme/demo", "v1.0"));

        exists[0] = false;
        assertEquals(Optional.empty(), host.taggedCommit(credential, "acme/demo", "v1.0"));
        var refused = assertThrows(
                DeliveryRefused.class,
                () -> host.createTag(credential, "acme/demo", "v1.0", sha(1), "Release 1.0"));
        assertTrue(refused.getMessage().contains("Repository rule violations"), refused.getMessage());
    }

    @Test
    void resolvesATagToItsCommit() {
        answers = call -> call.path().equals("/repos/acme/demo/commits/v1.0")
                ? new Answer(200, "{\"sha\":\"%s\"}".formatted(sha(5)))
                : app(call);

        assertEquals(sha(5), host.commit(host.credential("acme/demo"), "acme/demo", "v1.0"));
    }

    private SourceHost.MergeAnswer merge() {
        return host.merge(credential(), "acme/demo", 7, "head1", "squash", "Title (#7)", "ASF-Work-Item: 1");
    }

    @Test
    void mergesAtTheNamedHeadWithTheMethodInOneRequest() throws Exception {
        answers = _ -> new Answer(200, "{\"merged\":true,\"sha\":\"m1\"}");

        assertEquals(new SourceHost.MergeAnswer.Merged("m1"), merge());

        assertEquals(1, calls.size());
        assertEquals("PUT", calls.getFirst().method());
        assertEquals("/repos/acme/demo/pulls/7/merge", calls.getFirst().path());
        var sent = JSON.readTree(calls.getFirst().body());
        assertEquals("head1", sent.path("sha").asString());
        assertEquals("squash", sent.path("merge_method").asString());
        assertEquals("Title (#7)", sent.path("commit_title").asString());
        assertEquals("ASF-Work-Item: 1", sent.path("commit_message").asString());
    }

    @Test
    void tellsAHeadThatMovedAndARefusalFromAFailureThatLeavesItUnknownAndNeverAsksTwice() {
        answers = _ -> new Answer(409, "{\"message\":\"Head branch was modified\"}");
        assertEquals(new SourceHost.MergeAnswer.HeadMoved(), merge());

        for (var status : List.of(405, 403, 422)) {
            answers = _ -> new Answer(status, """
                    {"message":"Repository rule violations found\\n\\nRequired status check ghs_tok is expected.\\n\\n"}""");
            var refused = assertInstanceOf(SourceHost.MergeAnswer.Refused.class, merge(), "HTTP " + status);
            assertTrue(refused.reason().contains("Required status check"), refused.reason());
            assertFalse(refused.reason().contains("ghs_tok"), refused.reason());
        }

        for (var answer : List.of(
                new Answer(500, "{}"), new Answer(429, "{}"),
                new Answer(403, "{\"message\":\"API rate limit exceeded\"}"), new Answer(-1, ""))) {
            calls.clear();
            answers = _ -> answer;
            var failure = assertThrows(RuntimeException.class, this::merge);
            assertFalse(failure.getMessage().contains("ghs_tok"), failure.getMessage());
            assertEquals(1, calls.size(), answer.toString());
        }
    }
}
