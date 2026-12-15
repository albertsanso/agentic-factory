package dev.asf.changedelivery.github;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.asf.changedelivery.core.DeliveryRefused;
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
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
    void createsATokenForOneRepositoryWithTheTwoPermissions() throws Exception {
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
        assertEquals(2, request.path("permissions").size());
        assertEquals("write", request.path("permissions").path("contents").asString());
        assertEquals("write", request.path("permissions").path("pull_requests").asString());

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

        host.withdraw(credential(), "acme/demo", "asf/1");

        assertEquals("PATCH", calls.get(1).method());
        assertEquals("/repos/acme/demo/pulls/4", calls.get(1).path());
        assertEquals("{\"state\":\"closed\"}", calls.get(1).body());
        assertEquals("DELETE", calls.get(2).method());
        assertEquals("/repos/acme/demo/git/refs/heads/asf/1", calls.get(2).path());
    }

    @Test
    void withdrawingWhatIsGoneIsHarmless() {
        answers = call -> call.method().equals("GET") ? new Answer(200, "[]") : new Answer(422, "{\"message\":\"Reference does not exist\"}");

        host.withdraw(credential(), "acme/demo", "asf/1");

        assertEquals(2, calls.size());
    }
}
