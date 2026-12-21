package dev.asf.llmgateway.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.LlmException;
import dev.asf.platform.kernel.RunId;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** Against a local server that sends what each test says, and notices when the client closes the connection. */
class HttpLlmClientTest {

    private static final Duration IDLE = Duration.ofSeconds(1);
    private static final Completion ANSWER =
            new Completion("done", List.of(), "{}", Completion.Outcome.COMPLETED, "claude", 1, 2);
    private static final String STREAM = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n";
    private static final String HEARTBEAT = ": heartbeat\n\n";

    /** What the server does with the one connection it accepts. */
    private interface Script {
        void run(OutputStream out) throws IOException, InterruptedException;
    }

    private final CountDownLatch received = new CountDownLatch(1);
    private final CountDownLatch closed = new CountDownLatch(1);
    private ServerSocket server;
    /** Whether the server ends its side of the connection after the script. */
    private volatile boolean ends;

    @AfterEach
    void stop() throws IOException {
        server.close();
    }

    @Test
    void readsTheAnswerAtTheEndOfAStream() throws IOException {
        var client = client(out -> sendLast(out, STREAM + HEARTBEAT + completion()));

        assertEquals(ANSWER, client.complete(request()));
    }

    @Test
    void aProblemEventMeansWhatItsStatusMeans() throws IOException {
        for (var status : List.of(402, 500, 502, 503)) {
            var client = client(out -> sendLast(out, STREAM + HEARTBEAT
                    + "event: problem\ndata: {\"status\": %d, \"detail\": \"Because\"}\n\n".formatted(status)));

            var failure = assertThrows(LlmException.class, () -> client.complete(request()));

            assertEquals("Because", failure.getMessage());
            assertEquals(status == 503, failure.isRetryable(), "status " + status);
            server.close();
        }
    }

    @Test
    void aStreamThatBreaksOffIsTriedAgain() throws IOException {
        var half = completion().substring(0, completion().length() - 10);
        for (var end : List.of("", "event: completion\n", half)) {
            var client = client(out -> sendLast(out, STREAM + HEARTBEAT + end));

            var failure = assertThrows(LlmException.class, () -> client.complete(request()));

            assertTrue(failure.isRetryable(), failure.getMessage());
            server.close();
        }
    }

    @Test
    void silenceAfterAHeartbeatIsTriedAgain() throws Exception {
        var client = client(out -> send(out, STREAM + HEARTBEAT));

        var failure = assertThrows(LlmException.class, () -> client.complete(request()));

        assertTrue(failure.isRetryable());
        assertEquals("The LLM gateway sent nothing for 1 s", failure.getMessage());
        assertTrue(closed.await(5, TimeUnit.SECONDS));
    }

    @Test
    void heartbeatsKeepALongerCallAlive() throws IOException {
        var client = client(out -> {
            send(out, STREAM);
            for (int i = 0; i < 8; i++) {
                send(out, HEARTBEAT);
                Thread.sleep(300);
            }
            sendLast(out, completion());
        });

        assertEquals(ANSWER, client.complete(request()));
    }

    @Test
    void aGatewayThatSendsNothingAtFirstIsWaitedFor() throws IOException {
        var client = client(out -> {
            Thread.sleep(IDLE.multipliedBy(2));
            var json = JsonMapper.shared().writeValueAsString(ANSWER);
            send(out, "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: %d\r\n\r\n%s"
                    .formatted(json.length(), json));
        });

        assertEquals(ANSWER, client.complete(request()));
    }

    @Test
    void anInterruptBeforeTheStreamStartedClosesTheConnection() throws Exception {
        interrupt(client(out -> {}));
    }

    @Test
    void anInterruptDuringTheStreamClosesTheConnection() throws Exception {
        interrupt(client(out -> send(out, STREAM + HEARTBEAT)));
    }

    /** Calls on a virtual thread, and interrupts it once the server has the call. */
    private void interrupt(HttpLlmClient client) throws Exception {
        var failed = new CompletableFuture<Throwable>();
        var caller = Thread.ofVirtual().start(() -> {
            try {
                client.complete(request());
                failed.completeExceptionally(new AssertionError("The call was answered"));
            } catch (Throwable e) {
                failed.complete(e);
            }
        });
        assertTrue(received.await(5, TimeUnit.SECONDS));
        // Lets the caller read what was sent and wait for more.
        Thread.sleep(300);
        assertFalse(failed.isDone());
        var interrupted = System.nanoTime();
        caller.interrupt();

        assertTrue(failed.get(5, TimeUnit.SECONDS) instanceof LlmException);
        assertTrue(closed.await(5, TimeUnit.SECONDS));
        // Not the idle limit: the interrupt itself closed it.
        assertTrue(System.nanoTime() - interrupted < IDLE.toNanos() / 2);
    }

    private HttpLlmClient client(Script script) throws IOException {
        server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        var listening = server;
        Thread.ofPlatform().daemon().start(() -> {
            try (var connection = listening.accept()) {
                serve(connection, script);
            } catch (IOException | InterruptedException e) {
                // The test is over.
            }
        });
        var factory = new JdkClientHttpRequestFactory(HttpClient.newHttpClient());
        factory.setReadTimeout(Duration.ofSeconds(30));
        var http = RestClient.builder()
                .baseUrl("http://127.0.0.1:" + server.getLocalPort())
                .requestFactory(factory)
                .build();
        return new HttpLlmClient(http, IDLE);
    }

    private void serve(Socket connection, Script script) throws IOException, InterruptedException {
        var in = connection.getInputStream();
        in.read();
        script.run(connection.getOutputStream());
        if (ends) {
            // Without closing, which would reset the connection while the request is not read.
            connection.shutdownOutput();
        }
        received.countDown();
        try {
            while (in.read() >= 0) {
                // The rest of the request.
            }
        } catch (IOException e) {
            // A reset closes the connection too.
        }
        closed.countDown();
    }

    /** As the gateway does, ends the response with the stream. */
    private void sendLast(OutputStream out, String text) throws IOException {
        send(out, text);
        ends = true;
    }

    private static void send(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static String completion() {
        return "event: completion\ndata: " + JsonMapper.shared().writeValueAsString(ANSWER) + "\n\n";
    }

    private static CompletionRequest request() {
        return new CompletionRequest(new RunId(new UUID(0, 1)), "system", List.of(), List.of(), Map.of());
    }
}
