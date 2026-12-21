package dev.asf.llmgateway.rest;

import tools.jackson.databind.json.JsonMapper;
import org.springframework.http.MediaType;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.api.Completion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.api.BudgetCheck;
import dev.asf.governance.api.BudgetGuard;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.LlmException;
import dev.asf.llmgateway.client.HttpLlmClient;
import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.application.completeconversation.CompleteConversationCommandHandler;
import dev.asf.llmgateway.core.domain.model.PriceList;
import dev.asf.platform.kernel.RunId;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** What the gateway answers, at once and after heartbeats, and what its client makes of it. */
@SpringBootTest(classes = CompletionControllerTest.Gateway.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class CompletionControllerTest {

    private static final RunId USED_UP = new RunId(new UUID(0, 1));
    private static final RunId UNCHECKABLE = new RunId(new UUID(0, 2));
    private static final RunId ANSWERED = new RunId(new UUID(0, 3));
    private static final RunId SLOWLY_USED_UP = new RunId(new UUID(0, 4));

    private static final Duration INTERVAL = Duration.ofMillis(500);
    /** Long enough for two heartbeats. */
    private static final Duration SLOW = Duration.ofMillis(1200);

    /** Counted down when a call that hangs is interrupted. */
    private static volatile CountDownLatch interrupted = new CountDownLatch(1);

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(CompletionController.class)
    static class Gateway {

        @Bean
        HeartbeatInterval heartbeatInterval() {
            return new HeartbeatInterval(INTERVAL);
        }

        @Bean(destroyMethod = "close")
        UsageRecorder usageRecorder() {
            return new UsageRecorder(_ -> true, new PriceList(Map.of()), Clock.systemUTC());
        }

        @Bean
        CommandBus commandBus(UsageRecorder usage) {
            BudgetGuard guard = runId -> {
                if (runId.equals(UNCHECKABLE)) {
                    throw new IllegalStateException("The control plane is down");
                }
                if (runId.equals(SLOWLY_USED_UP)) {
                    pause(SLOW);
                }
                var spent = new BigDecimal(runId.equals(ANSWERED) ? "0" : "6.12");
                return Optional.of(new BudgetCheck(
                        new BigDecimal("6"), spent, new BigDecimal("40"), spent, "claude", "high"));
            };
            return new SynchronousCommandBus(List.of(new CompleteConversationCommandHandler(
                    // Answers as the system prompt says, if the call allows a summary.
                    (route, request) -> {
                        if (!request.runId().equals(ANSWERED)) {
                            throw new AssertionError("The provider must not be called");
                        }
                        var system = request.system().split(":");
                        if (system[0].equals("slow")) {
                            pause(SLOW);
                            switch (system[1]) {
                                case "503" -> throw new ModelFailure("Claude is overloaded", true, null);
                                case "502" -> throw new ModelFailure("Claude rejected the request", false, null);
                                case "boom" -> throw new UnsupportedOperationException("boom");
                                default -> {}
                            }
                        } else if (system[0].equals("after")) {
                            pause(Duration.ofMillis(Integer.parseInt(system[1])));
                        } else if (system[0].equals("hang")) {
                            try {
                                Thread.sleep(Duration.ofSeconds(30));
                            } catch (InterruptedException e) {
                                interrupted.countDown();
                                throw new ModelFailure("interrupted", true, e);
                            }
                        }
                        var outcome = route.compactAtTokens() == null
                                ? ModelAnswer.Outcome.COMPLETED
                                : ModelAnswer.Outcome.valueOf(request.system());
                        return new ModelAnswer("", List.of(), "{}", outcome, "claude", 1, 1, List.of());
                    },
                    10,
                    150_000,
                    usage,
                    new RunAllowance(guard, usage),
                    new dev.asf.llmgateway.core.Redactor(java.util.Set.of()))));
        }
    }

    @LocalServerPort
    int port;

    @Test
    void aUsedUpBudgetIsNotTriedAgainAndSaysWhy() {
        var failure = assertThrows(LlmException.class, () -> complete(USED_UP));

        assertFalse(failure.isRetryable());
        assertEquals("The budget of this run is used up: $6.12 of $6.00 spent", failure.getMessage());
        assertEquals(402, status(failure));
    }

    @Test
    void aBudgetThatCannotBeCheckedIsTriedAgain() {
        var failure = assertThrows(LlmException.class, () -> complete(UNCHECKABLE));

        assertTrue(failure.isRetryable());
        assertEquals(503, status(failure));
    }

    @Test
    void bothOutcomesOfASummaryArrive() {
        var client = client();

        for (var outcome : List.of(Completion.Outcome.COMPACTED, Completion.Outcome.NOT_COMPACTED)) {
            var request = new CompletionRequest(ANSWERED, outcome.name(), List.of(), List.of(), Map.of(), 1, true);

            assertEquals(outcome, client.complete(request).outcome());
        }
    }

    @Test
    void aRequestWithoutTheFieldIsNotAllowedASummary() {
        var answer = RestClient.create("http://localhost:" + port)
                .post()
                .uri("/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"runId": %s, "system": "COMPACTED", "conversation": [], "tools": [], "outputSchema": {}}
                        """.formatted(JsonMapper.shared().writeValueAsString(ANSWERED)))
                .retrieve()
                .body(Completion.class);

        assertEquals(Completion.Outcome.COMPLETED, answer.outcome());
    }

    @Test
    void aSlowAnswerComesAfterHeartbeatsInAStream() throws Exception {
        var response = post(ANSWERED, "slow:ok", "text/event-stream, application/json");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("text/event-stream"));
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
        assertEquals("no", response.headers().firstValue("X-Accel-Buffering").orElseThrow());
        assertTrue(response.body().startsWith(": heartbeat\n\n: heartbeat\n\n"), response.body());
        assertTrue(response.body().contains("event: completion\ndata: {"), response.body());
        assertEquals(Completion.Outcome.COMPLETED, client().complete(request(ANSWERED, "slow:ok")).outcome());
    }

    @Test
    void aSlowFailureKeepsItsMeaning() {
        var usedUp = assertThrows(LlmException.class, () -> client().complete(request(SLOWLY_USED_UP, "")));
        assertFalse(usedUp.isRetryable());
        assertEquals("The budget of this run is used up: $6.12 of $6.00 spent", usedUp.getMessage());

        var overloaded = assertThrows(LlmException.class, () -> client().complete(request(ANSWERED, "slow:503")));
        assertTrue(overloaded.isRetryable());
        assertEquals("Claude is overloaded", overloaded.getMessage());

        var rejected = assertThrows(LlmException.class, () -> client().complete(request(ANSWERED, "slow:502")));
        assertFalse(rejected.isRetryable());
        assertEquals("Claude rejected the request", rejected.getMessage());

        var unexpected = assertThrows(LlmException.class, () -> client().complete(request(ANSWERED, "slow:boom")));
        assertFalse(unexpected.isRetryable());
        assertEquals("The LLM gateway answered 500", unexpected.getMessage());
    }

    @Test
    void aSlowFailureIsAProblemEventWithItsStatus() throws Exception {
        var response = post(ANSWERED, "slow:503", "text/event-stream");

        assertEquals(200, response.statusCode());
        var data = response.body().substring(response.body().indexOf("event: problem\ndata: ") + 21).strip();
        assertEquals(503, JsonMapper.shared().readTree(data).path("status").asInt(), data);
    }

    @Test
    void aQuickCallKeepsItsStatusAndJson() throws Exception {
        var accept = "text/event-stream, application/json";
        var answered = post(ANSWERED, "quick", accept);
        var refused = post(USED_UP, "quick", accept);

        assertEquals(200, answered.statusCode());
        assertTrue(answered.body().startsWith("{"), answered.body());
        assertEquals(402, refused.statusCode());
        assertTrue(refused.body().startsWith("{"), refused.body());
    }

    @Test
    void aCallerWithoutTheStreamGetsASlowAnswerAndFailureAsBefore() throws Exception {
        var answered = post(ANSWERED, "slow:ok", "application/json");
        var failed = post(ANSWERED, "slow:503", "application/json");
        var usedUp = post(SLOWLY_USED_UP, "", "application/json");

        assertEquals(200, answered.statusCode());
        assertTrue(answered.body().startsWith("{"), answered.body());
        assertEquals(503, failed.statusCode());
        assertTrue(failed.body().contains("Claude is overloaded"), failed.body());
        assertEquals(402, usedUp.statusCode());
    }

    @Test
    void aClosedConnectionInterruptsTheCallWithinTwoIntervals() throws Exception {
        interrupted = new CountDownLatch(1);
        var body = body(ANSWERED, "hang");
        long closed;
        try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.getOutputStream().write(("POST /completions HTTP/1.1\r\nHost: localhost\r\n"
                            + "Accept: text/event-stream\r\nContent-Type: application/json\r\n"
                            + "Content-Length: %d\r\n\r\n%s".formatted(body.length(), body))
                    .getBytes(StandardCharsets.UTF_8));
            var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            String line;
            do {
                line = in.readLine();
            } while (!line.equals(": heartbeat"));
            closed = System.nanoTime();
        }

        assertTrue(interrupted.await(5, TimeUnit.SECONDS));
        var taken = Duration.ofNanos(System.nanoTime() - closed);
        assertTrue(taken.compareTo(INTERVAL.multipliedBy(2).plusMillis(500)) < 0, taken.toString());
    }

    @Test
    void everyStreamOfACallThatEndsAtTheMomentOfAHeartbeatIsWellFormed() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var responses = new ArrayList<Future<HttpResponse<String>>>();
            for (int i = 0; i < 200; i++) {
                var millis = INTERVAL.toMillis() * (1 + i % 2) - 5 + i % 11;
                responses.add(executor.submit(() -> post(ANSWERED, "after:" + millis, "text/event-stream, application/json")));
            }
            for (var response : responses) {
                var body = response.get().body();
                assertEquals(200, response.get().statusCode());
                assertTrue(
                        body.matches("(: heartbeat\n\n)+event: completion\ndata: \\{.*}\n\n|\\{.*}"), body);
            }
        }
    }

    private HttpLlmClient client() {
        return new HttpLlmClient(RestClient.create("http://localhost:" + port), Duration.ofSeconds(5));
    }

    private HttpResponse<String> post(RunId runId, String system, String accept) throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            return http.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/completions"))
                            .header("Accept", accept)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(body(runId, system)))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }

    private static String body(RunId runId, String system) {
        return JsonMapper.shared().writeValueAsString(request(runId, system));
    }

    private static CompletionRequest request(RunId runId, String system) {
        return new CompletionRequest(runId, system, List.of(), List.of(), Map.of());
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private void complete(RunId runId) {
        client()
                .complete(new CompletionRequest(runId, "system", List.of(), List.of(), Map.of()));
    }

    private static int status(LlmException failure) {
        return ((RestClientResponseException) failure.getCause()).getStatusCode().value();
    }
}
