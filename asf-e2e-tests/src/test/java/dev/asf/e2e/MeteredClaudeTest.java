package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MeteredClaudeTest {

    private static final String SECRET = "sk-test-secret-credential";

    private final HttpClient client = HttpClient.newHttpClient();
    private final List<String> forwarded = new CopyOnWriteArrayList<>();
    private HttpServer api;
    private MeteredClaude proxy;
    private volatile int status = 200;
    private volatile String answer;

    @BeforeEach
    void start() throws IOException {
        api = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        api.createContext("/v1/messages", exchange -> {
            try (exchange) {
                forwarded.add(exchange.getRequestURI()
                        + " " + exchange.getRequestHeaders().getFirst("x-api-key")
                        + " " + exchange.getRequestHeaders().getFirst("anthropic-beta")
                        + " " + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                var bytes = answer.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        api.start();
        proxy = proxy("2");
    }

    @AfterEach
    void stop() {
        proxy.close();
        api.stop(0);
        client.close();
    }

    @Test
    void forwardsTheRenewalOfASignInWithoutChargingOrLoggingIt() throws Exception {
        api.createContext("/v1/oauth/token", exchange -> {
            try (exchange) {
                forwarded.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                var bytes = ("{\"access_token\": \"" + SECRET + "\"}").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        var output = new ByteArrayOutputStream();
        var console = System.out;
        System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
        HttpResponse<String> response;
        try {
            response = client.send(
                    HttpRequest.newBuilder(URI.create(proxy.url() + "/v1/oauth/token"))
                            .POST(HttpRequest.BodyPublishers.ofString("{\"refresh_token\": \"" + SECRET + "\"}"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        } finally {
            System.setOut(console);
        }

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains(SECRET);
        assertThat(forwarded).containsExactly("{\"refresh_token\": \"" + SECRET + "\"}");
        assertThat(proxy.totals().calls()).isZero();
        assertThat(proxy.totals().cost()).isZero();
        assertThat(output.toString(StandardCharsets.UTF_8)).doesNotContain(SECRET);
    }

    @Test
    void passesRequestAndAnswerUnchangedAndCountsCachedTokens() throws Exception {
        answer = stream("claude-opus-5-5", """
                "input_tokens": 1000, "cache_read_input_tokens": 100000, "cache_creation_input_tokens": 3000,
                "cache_creation": {"ephemeral_5m_input_tokens": 1000, "ephemeral_1h_input_tokens": 2000}""",
                "\"output_tokens\": 400");
        var request = request("claude-opus-5-5", 16_000);

        var response = send(request);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(answer);
        assertThat(forwarded).containsExactly("/v1/messages?beta=true " + SECRET + " some-beta " + request);
        // 1,000 at $5, 1,000 at $6.25, 2,000 at $10, 100,000 at $0.50 and 400 at $25 per million.
        assertThat(proxy.totals()).isEqualTo(new MeteredClaude.Totals(
                1, 1000, 3000, 100_000, 400, new BigDecimal("0.09125"), List.of("claude-opus-5-5")));
    }

    @Test
    void countsAnAttemptThatNamesNoModel() throws Exception {
        answer = stream("claude-opus-5-5", "\"input_tokens\": 2000", """
                "output_tokens": 300, "input_tokens": 2000, "iterations": [
                  {"type": "message", "model": null, "input_tokens": 2000, "output_tokens": 300}]""");

        var response = send(request("claude-opus-5-5", 16_000));

        assertThat(response.body()).isEqualTo(answer);
        assertThat(proxy.totals().cost()).isEqualByComparingTo("0.0175");
        assertThat(proxy.totals().models()).containsExactly("claude-opus-5-5");
    }

    @Test
    void countsARefusedAttemptThatTheApiBills() throws Exception {
        answer = stream("claude-opus-5", "\"input_tokens\": 2000", """
                "output_tokens": 300, "input_tokens": 2000, "iterations": [
                  {"type": "message", "model": "claude-opus-5-5", "input_tokens": 2000, "output_tokens": 100},
                  {"type": "fallback_message", "model": "claude-opus-5", "input_tokens": 2000, "output_tokens": 300}]""");

        send(request("claude-opus-5-5", 16_000));

        assertThat(proxy.totals().cost()).isEqualByComparingTo("0.03");
        assertThat(proxy.totals().inputTokens()).isEqualTo(4000);
        assertThat(proxy.totals().outputTokens()).isEqualTo(400);
        assertThat(proxy.totals().models()).containsExactly("claude-opus-5", "claude-opus-5-5");
    }

    @Test
    void refusesAnAnswerOfAnUnknownModelAndEveryRequestAfterIt() throws Exception {
        answer = stream("claude-unheard-of", "\"input_tokens\": 10", "\"output_tokens\": 10");

        var response = send(request("claude-opus-5-5", 16_000));

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("No known price for claude-unheard-of");
        // What it cost is not known, so all that was reserved counts.
        assertThat(proxy.totals().cost()).isGreaterThan(new BigDecimal("0.4"));
        assertThat(send(request("claude-opus-5-5", 16_000)).statusCode()).isEqualTo(400);
        assertThat(forwarded).hasSize(1);
    }

    @Test
    void endsTheStreamWhenAnUnknownModelTakesOver() throws Exception {
        answer = stream("claude-opus-5-5", "\"input_tokens\": 10", "\"output_tokens\": 10")
                .replace(event("message_stop", "{\"type\": \"message_stop\"}"), "")
                + event("content_block_start", """
                        {"type": "content_block_start", "index": 1, "content_block": {"type": "fallback", \
                        "from": {"model": "claude-opus-5-5"}, "to": {"model": "claude-unheard-of"}}}""");

        var response = send(request("claude-opus-5-5", 16_000));

        assertThat(response.body()).contains("event: error", "claude-unheard-of").doesNotContain("\"fallback\"");
        assertThat(send(request("claude-opus-5-5", 16_000)).statusCode()).isEqualTo(400);
    }

    @Test
    void doesNotForwardARequestForAnUnknownModel() throws Exception {
        var response = send(request("claude-unheard-of", 16_000));

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(forwarded).isEmpty();
        assertThat(proxy.totals().cost()).isEqualByComparingTo("0");
    }

    @Test
    void refusesARequestThatCouldExceedTheLimit() throws Exception {
        proxy.close();
        proxy = proxy("1");
        // Each answer costs $0.40, and each request could cost a little more than that.
        answer = stream("claude-opus-5-5", "\"input_tokens\": 0", "\"output_tokens\": 16000");

        assertThat(send(request("claude-opus-5-5", 16_000)).statusCode()).isEqualTo(200);
        assertThat(send(request("claude-opus-5-5", 16_000)).statusCode()).isEqualTo(200);
        var refused = send(request("claude-opus-5-5", 16_000));

        assertThat(refused.statusCode()).isEqualTo(400);
        assertThat(refused.body()).contains("invalid_request_error", "Cost limit of $1 reached");
        assertThat(forwarded).hasSize(2);
        assertThat(proxy.totals().cost()).isEqualByComparingTo("0.8");
    }

    @Test
    void chargesTheReservationForAnAnswerThatBreaksOff() throws Exception {
        answer = stream("claude-opus-5-5", "\"input_tokens\": 10", "\"output_tokens\": 10")
                .replace(event("message_stop", "{\"type\": \"message_stop\"}"), "");

        send(request("claude-opus-5-5", 16_000));

        assertThat(proxy.totals().cost()).isGreaterThan(new BigDecimal("0.4"));
    }

    @Test
    void chargesNothingForAnErrorOfTheApi() throws Exception {
        status = 529;
        answer = "{\"type\": \"error\", \"error\": {\"type\": \"overloaded_error\", \"message\": \"Overloaded\"}}";

        var response = send(request("claude-opus-5-5", 16_000));

        assertThat(response.statusCode()).isEqualTo(529);
        assertThat(response.body()).isEqualTo(answer);
        assertThat(proxy.totals().cost()).isEqualByComparingTo("0");
    }

    @Test
    void logsNeitherTheCredentialNorTheConversation() throws Exception {
        var logged = new ByteArrayOutputStream();
        var out = System.out;
        var err = System.err;
        try (var capture = new PrintStream(logged, true, StandardCharsets.UTF_8)) {
            System.setOut(capture);
            System.setErr(capture);
            answer = stream("claude-opus-5-5", "\"input_tokens\": 10", "\"output_tokens\": 10");
            send(request("claude-opus-5-5", 16_000));
            status = 401;
            send(request("claude-opus-5-5", 16_000));
            send(request("claude-opus-5-5", 1_000_000));
        } finally {
            System.setOut(out);
            System.setErr(err);
        }

        assertThat(logged.toString(StandardCharsets.UTF_8))
                .contains("spent", "Cost limit")
                .doesNotContain(SECRET, "a private conversation", "Finished");
    }

    private MeteredClaude proxy(String limit) throws IOException {
        return new MeteredClaude("http://127.0.0.1:" + api.getAddress().getPort(), new BigDecimal(limit));
    }

    private static String request(String model, int maxTokens) {
        return """
                {"model": "%s", "max_tokens": %d, "stream": true, \
                "messages": [{"role": "user", "content": "a private conversation"}]}"""
                .formatted(model, maxTokens);
    }

    private HttpResponse<String> send(String body) throws Exception {
        return client.send(
                HttpRequest.newBuilder(URI.create(proxy.url() + "/v1/messages?beta=true"))
                        .header("x-api-key", SECRET)
                        .header("anthropic-beta", "some-beta")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /** A streamed answer whose usage is split over the first and the last event, as the API sends it. */
    private static String stream(String model, String startUsage, String endUsage) {
        return event("message_start", """
                {"type": "message_start", "message": {"model": "%s", "usage": {%s}}}"""
                        .formatted(model, oneLine(startUsage)))
                + event("content_block_delta", """
                        {"type": "content_block_delta", "index": 0, \
                        "delta": {"type": "text_delta", "text": "Finished"}}""")
                + event("message_delta", """
                        {"type": "message_delta", "delta": {"stop_reason": "end_turn"}, "usage": {%s}}"""
                        .formatted(oneLine(endUsage)))
                + event("message_stop", "{\"type\": \"message_stop\"}");
    }

    private static String oneLine(String json) {
        return json.replace("\n", " ");
    }

    private static String event(String type, String data) {
        return "event: %s\ndata: %s\n\n".formatted(type, data);
    }
}
