package dev.asf.llmgateway.adapter.anthropic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.sun.net.httpserver.HttpServer;
import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.domain.model.Message;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.model.TokenUsage;
import dev.asf.platform.kernel.RunId;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Against a local server that answers as the Messages API streams. */
class AnthropicModelProviderTest {

    private static final String REQUESTED = "claude-opus-5-5";

    private HttpServer server;
    private AnthropicClient client;
    private volatile int status = 200;
    private volatile String body = "";
    /** Whether the connection closes before the announced length of the answer is reached. */
    private volatile boolean cut;
    /** What the last request held. */
    private volatile String sent = "";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                sent = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                var bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", status == 200 ? "text/event-stream" : "application/json");
                exchange.sendResponseHeaders(status, bytes.length + (cut ? 100 : 0));
                exchange.getResponseBody().write(bytes);
                exchange.getResponseBody().flush();
            }
        });
        server.start();
        client = AnthropicOkHttpClient.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .apiKey("test")
                .maxRetries(0)
                .build();
    }

    @AfterEach
    void stop() {
        client.close();
        server.stop(0);
    }

    @Test
    void reportsTheUsageOfAPlainAnswer() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1")
                + text()
                + end("end_turn", "\"output_tokens\": 20");

        var answer = complete();

        assertEquals(List.of(new TokenUsage(REQUESTED, 10, 0, 0, 0, 20)), answer.usages());
        assertEquals(10, answer.inputTokens());
        assertEquals(20, answer.outputTokens());
    }

    @Test
    void reportsCacheWritesOfBothDurationsAndCacheReads() {
        body = start("""
                        "input_tokens": 10, "output_tokens": 1, "cache_creation_input_tokens": 70,
                        "cache_read_input_tokens": 80,
                        "cache_creation": {"ephemeral_5m_input_tokens": 30, "ephemeral_1h_input_tokens": 40}""")
                + text()
                + end("end_turn", "\"output_tokens\": 20");

        var answer = complete();

        assertEquals(List.of(new TokenUsage(REQUESTED, 10, 30, 40, 80, 20)), answer.usages());
        assertEquals(160, answer.inputTokens());
    }

    @Test
    void takesTheRequestedModelForAnEntryWithoutOne() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1")
                + text()
                + end("end_turn", """
                        "output_tokens": 20, "iterations": [
                          {"type": "message", "input_tokens": 10, "output_tokens": 20,
                           "cache_creation_input_tokens": 5, "cache_read_input_tokens": 0}]""");

        assertEquals(List.of(new TokenUsage(REQUESTED, 10, 5, 0, 0, 20)), complete().usages());
    }

    @Test
    void reportsADeclinedAttemptAndTheFallbackThatFollowed() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1")
                + block(0, "{\"type\": \"fallback\", \"from\": {\"model\": \"claude-opus-5-5\"},"
                        + " \"to\": {\"model\": \"claude-opus-5\"}}")
                + end("end_turn", """
                        "input_tokens": 12, "output_tokens": 20, "iterations": [
                          {"type": "message", "model": "claude-opus-5-5", "input_tokens": 10, "output_tokens": 3,
                           "cache_creation_input_tokens": 0, "cache_read_input_tokens": 7},
                          {"type": "fallback_message", "model": "claude-opus-5", "input_tokens": 12,
                           "output_tokens": 20, "cache_creation_input_tokens": 9, "cache_read_input_tokens": 0,
                           "cache_creation": {"ephemeral_5m_input_tokens": 0, "ephemeral_1h_input_tokens": 9}}]""");

        assertEquals(
                List.of(
                        new TokenUsage(REQUESTED, 10, 0, 0, 7, 3),
                        new TokenUsage("claude-opus-5", 12, 0, 9, 0, 20)),
                complete().usages());
    }

    private static String thinking(int index, String summary) {
        return event("content_block_start", ("\"index\": %d, \"content_block\": {\"type\": \"thinking\", \"thinking\": \"\","
                        + " \"signature\": \"\"}").formatted(index))
                + event("content_block_delta", "\"index\": %d, \"delta\": {\"type\": \"thinking_delta\", \"thinking\": \"%s\"}"
                        .formatted(index, summary))
                + event("content_block_delta", "\"index\": %d, \"delta\": {\"type\": \"signature_delta\", \"signature\": \"sig-%d\"}"
                        .formatted(index, index))
                + event("content_block_stop", "\"index\": %d".formatted(index));
    }

    @Test
    void asksForSummarizedThinkingAndReturnsTheSummary() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1")
                + thinking(0, "I check the file first")
                + block(1, "{\"type\": \"text\", \"text\": \"{}\"}")
                + end("end_turn", "\"output_tokens\": 20");

        var answer = complete();

        assertTrue(sent.contains("\"thinking\""), sent);
        assertTrue(sent.replace(" ", "").contains("\"display\":\"summarized\""), sent);
        assertTrue(sent.replace(" ", "").contains("\"type\":\"adaptive\""), sent);
        assertEquals("I check the file first", answer.reasoning());
        // The block goes back to the model as it came, signature included.
        assertTrue(answer.turn().contains("I check the file first"));
        assertTrue(answer.turn().contains("sig-0"));
    }

    @Test
    void anAnswerWithoutThinkingHasNoSummary() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1") + text() + end("end_turn", "\"output_tokens\": 20");

        assertEquals(null, complete().reasoning());
    }

    @Test
    void leavesOutThinkingBeforeAFallback() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1")
                + thinking(0, "void thoughts")
                + block(1, "{\"type\": \"fallback\", \"from\": {\"model\": \"claude-opus-5-5\"},"
                        + " \"to\": {\"model\": \"claude-opus-5\"}}")
                + thinking(2, "real thoughts")
                + block(3, "{\"type\": \"text\", \"text\": \"{}\"}")
                + end("end_turn", "\"output_tokens\": 20");

        var answer = complete();

        assertEquals("real thoughts", answer.reasoning());
        assertFalse(answer.turn().contains("void thoughts"));
    }

    @Test
    void reportsTheUsageOfARefusal() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1") + end("refusal", "\"output_tokens\": 2");

        var answer = complete();

        assertEquals(ModelAnswer.Outcome.REFUSED, answer.outcome());
        assertEquals(List.of(new TokenUsage(REQUESTED, 10, 0, 0, 0, 2)), answer.usages());
    }

    @Test
    void reportsTheUsageOfATruncatedAnswer() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1")
                + text()
                + end("max_tokens", "\"output_tokens\": 100");

        var answer = complete();

        assertEquals(ModelAnswer.Outcome.TRUNCATED, answer.outcome());
        assertEquals(List.of(new TokenUsage(REQUESTED, 10, 0, 0, 0, 100)), answer.usages());
    }

    @Test
    void reportsWhatWasUsedUntilTheStreamBrokeOff() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1") + text();
        cut = true;

        var failure = assertThrows(ModelFailure.class, this::complete);

        assertTrue(failure.isRetryable());
        assertEquals(List.of(new TokenUsage(REQUESTED, 10, 0, 0, 0, 1)), failure.usages());
    }

    @Test
    void reportsWhatWasUsedWhenTheStreamEndsTooEarly() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1") + text();

        var failure = assertThrows(ModelFailure.class, this::complete);

        assertTrue(failure.isRetryable());
        assertEquals(List.of(new TokenUsage(REQUESTED, 10, 0, 0, 0, 1)), failure.usages());
    }

    @Test
    void reportsNoUsageForAnErrorWithoutAnAnswer() {
        status = 400;
        body = "{\"type\": \"error\", \"error\": {\"type\": \"invalid_request_error\", \"message\": \"no\"}}";

        var failure = assertThrows(ModelFailure.class, this::complete);

        assertEquals(List.of(), failure.usages());
    }

    @Test
    void asksForNoSummaryWithoutAThresholdAndWithoutASummary() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1") + text() + end("end_turn", "\"output_tokens\": 20");

        complete();

        assertFalse(sent.contains("context_management"), sent);
    }

    @Test
    void asksForASummaryAtTheThresholdAndPauses() {
        body = start("\"input_tokens\": 10, \"output_tokens\": 1") + text() + end("end_turn", "\"output_tokens\": 20");

        complete(150_000, new Message("Do it", null, null));

        var request = sent.replace(" ", "");
        assertTrue(request.contains("\"type\":\"compact_20260112\""), sent);
        assertTrue(request.contains("\"value\":150000"), sent);
        assertTrue(request.contains("\"pause_after_compaction\":true"), sent);
        assertTrue(sent.contains("placeholders exactly as written"), sent);
    }

    @Test
    void returnsASummaryAndSendsItBackAsItCame() {
        body = start("\"input_tokens\": 0, \"output_tokens\": 0")
                + compaction("\"I read the file\"")
                + end("compaction", """
                        "output_tokens": 0, "iterations": [
                          {"type": "compaction", "input_tokens": 180000, "output_tokens": 3500,
                           "cache_creation_input_tokens": 12, "cache_read_input_tokens": 34}]""");

        var summary = complete(150_000, new Message("Do it", null, null));

        assertEquals(ModelAnswer.Outcome.COMPACTED, summary.outcome());
        assertEquals("I read the file", summary.text());
        assertEquals(List.of(), summary.toolCalls());
        assertEquals(List.of(new TokenUsage(REQUESTED, 180000, 12, 0, 34, 3500)), summary.usages());

        body = start("\"input_tokens\": 10, \"output_tokens\": 1") + text() + end("end_turn", "\"output_tokens\": 20");
        complete(null, new Message("Do it", null, null), new Message(null, summary.turn(), null));

        var request = sent.replace(" ", "");
        assertTrue(request.contains("\"type\":\"compaction\""), sent);
        assertTrue(sent.contains("I read the file"), sent);
        // Without a threshold, the earlier summary keeps its effect and no new one is written.
        assertTrue(request.contains("\"value\":1000000"), sent);
    }

    @Test
    void aSummaryWithoutContentIsNoSummaryWhateverTheStopReason() {
        for (var stopReason : List.of("compaction", "refusal")) {
            body = start("\"input_tokens\": 0, \"output_tokens\": 0")
                    + block(0, "{\"type\": \"compaction\", \"content\": null}")
                    + end(stopReason, """
                            "output_tokens": 0, "iterations": [
                              {"type": "compaction", "input_tokens": 100, "output_tokens": 7,
                               "cache_creation_input_tokens": 0, "cache_read_input_tokens": 0}]""");

            var answer = complete(150_000, new Message("Do it", null, null));

            assertEquals(ModelAnswer.Outcome.NOT_COMPACTED, answer.outcome(), stopReason);
            assertEquals(List.of(new TokenUsage(REQUESTED, 100, 0, 0, 0, 7)), answer.usages());
        }
    }

    @Test
    void anInterruptBeforeTheAnswerClosesTheConnectionAndIsNotRetried() throws Exception {
        try (var claude = new HeldClaude("")) {
            var interrupted = interrupt(claude);

            assertTrue(interrupted.failure().isRetryable());
            assertTrue(interrupted.flag());
            assertEquals(List.of(), interrupted.failure().usages());
            assertTrue(claude.closed.await(5, TimeUnit.SECONDS));
            assertEquals(1, claude.connections());
        }
    }

    @Test
    void anInterruptDuringTheAnswerClosesTheConnectionAndCarriesTheUsageUntilThen() throws Exception {
        try (var claude = new HeldClaude(start("\"input_tokens\": 10, \"output_tokens\": 1") + text())) {
            var interrupted = interrupt(claude);

            assertTrue(interrupted.failure().isRetryable());
            assertTrue(interrupted.flag());
            assertEquals(List.of(new TokenUsage(REQUESTED, 10, 0, 0, 0, 1)), interrupted.failure().usages());
            assertTrue(claude.closed.await(5, TimeUnit.SECONDS));
            assertEquals(1, claude.connections());
        }
    }

    @Test
    void makesNoCallOnAThreadThatIsAlreadyInterrupted() {
        Thread.currentThread().interrupt();
        try {
            var failure = assertThrows(ModelFailure.class, this::complete);

            assertTrue(failure.isRetryable());
            assertEquals("", sent);
        } finally {
            Thread.interrupted();
        }
    }

    private record Interrupted(ModelFailure failure, boolean flag) {}

    /** Calls on a virtual thread, as the gateway does, and interrupts it once Claude has the call. */
    private Interrupted interrupt(HeldClaude claude) throws Exception {
        // As the gateway has it: with retries.
        var held = AnthropicOkHttpClient.builder()
                .baseUrl("http://127.0.0.1:" + claude.port())
                .apiKey("test")
                .build();
        try {
            var result = new CompletableFuture<Interrupted>();
            var caller = Thread.ofVirtual().start(() -> {
                try {
                    new AnthropicModelProvider(held).complete(
                            new ModelRoute(REQUESTED, "high", 100, null),
                            new ModelRequest(new RunId(UUID.randomUUID()), "system",
                                    List.of(new Message("Do it", null, null)), List.of(), Map.of("type", "object")));
                    result.completeExceptionally(new AssertionError("The call was answered"));
                } catch (ModelFailure e) {
                    result.complete(new Interrupted(e, Thread.currentThread().isInterrupted()));
                } catch (Throwable e) {
                    result.completeExceptionally(e);
                }
            });
            assertTrue(claude.called.await(5, TimeUnit.SECONDS));
            // Lets the caller read what was sent and wait for more.
            Thread.sleep(500);
            caller.interrupt();
            return result.get(5, TimeUnit.SECONDS);
        } finally {
            held.close();
        }
    }

    /** Sends the start of an answer, or nothing, and then waits until the caller closes the connection. */
    private static final class HeldClaude implements AutoCloseable {

        final CountDownLatch called = new CountDownLatch(1);
        final CountDownLatch closed = new CountDownLatch(1);
        private final AtomicInteger connections = new AtomicInteger();
        private final ServerSocket socket = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());

        HeldClaude(String start) throws IOException {
            Thread.ofPlatform().daemon().start(() -> {
                try {
                    while (true) {
                        var connection = socket.accept();
                        connections.incrementAndGet();
                        Thread.ofPlatform().daemon().start(() -> serve(connection, start));
                    }
                } catch (IOException e) {
                    // Closed: the test is over.
                }
            });
        }

        private void serve(Socket connection, String start) {
            try (connection) {
                var in = connection.getInputStream();
                in.read();
                if (!start.isEmpty()) {
                    var head = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n";
                    connection.getOutputStream().write((head + start).getBytes(StandardCharsets.UTF_8));
                    connection.getOutputStream().flush();
                }
                called.countDown();
                while (in.read() >= 0) {
                    // The rest of the request.
                }
                closed.countDown();
            } catch (IOException e) {
                // A reset closes the connection too.
                closed.countDown();
            }
        }

        int port() {
            return socket.getLocalPort();
        }

        int connections() {
            return connections.get();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    private static String compaction(String content) {
        return event("content_block_start",
                        "\"index\": 0, \"content_block\": {\"type\": \"compaction\", \"content\": null}")
                + event("content_block_delta",
                        "\"index\": 0, \"delta\": {\"type\": \"compaction_delta\", \"content\": %s}".formatted(content))
                + event("content_block_stop", "\"index\": 0");
    }

    private ModelAnswer complete() {
        return complete(null, new Message("Do it", null, null));
    }

    private ModelAnswer complete(Integer compactAtTokens, Message... conversation) {
        var request = new ModelRequest(
                new RunId(UUID.randomUUID()), "system", List.of(conversation), List.of(), Map.of("type", "object"));
        return new AnthropicModelProvider(client)
                .complete(new ModelRoute(REQUESTED, "high", 100, compactAtTokens), request);
    }

    private static String start(String usage) {
        return event("message_start", """
                "message": {"id": "msg_1", "type": "message", "role": "assistant", "model": "%s", "content": [],
                "usage": {%s}}""".formatted(REQUESTED, usage));
    }

    private static String text() {
        return block(0, "{\"type\": \"text\", \"text\": \"{}\"}");
    }

    private static String block(int index, String block) {
        return event("content_block_start", "\"index\": %d, \"content_block\": %s".formatted(index, block))
                + event("content_block_stop", "\"index\": %d".formatted(index));
    }

    private static String end(String stopReason, String usage) {
        return event("message_delta", "\"delta\": {\"stop_reason\": \"%s\"}, \"usage\": {%s}"
                        .formatted(stopReason, usage))
                + event("message_stop", null);
    }

    private static String event(String type, String fields) {
        var data = "{\"type\": \"%s\"%s}".formatted(type, fields == null ? "" : ", " + fields.replace("\n", " "));
        return "event: %s\ndata: %s\n\n".formatted(type, data);
    }
}
