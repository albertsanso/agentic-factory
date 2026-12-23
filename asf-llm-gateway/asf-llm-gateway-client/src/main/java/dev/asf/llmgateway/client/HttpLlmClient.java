package dev.asf.llmgateway.client;

import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.CompletionRequest;
import dev.asf.llmgateway.api.LlmApi;
import dev.asf.llmgateway.api.LlmException;
import java.io.BufferedReader;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks for an event stream, which a gateway uses for a call that takes long, and reads either that or a plain
 * answer. In a stream, silence longer than the idle limit means that the gateway is lost. Before the stream starts,
 * only the read timeout of the {@link RestClient} applies: a silent gateway may be one that answers with no stream.
 */
public class HttpLlmClient implements LlmApi {

    private static final String ACCEPT = MediaType.TEXT_EVENT_STREAM_VALUE + ", " + MediaType.APPLICATION_JSON_VALUE;

    private final RestClient http;
    private final Duration idleTimeout;

    public HttpLlmClient(RestClient http, Duration idleTimeout) {
        this.http = http;
        this.idleTimeout = idleTimeout;
    }

    @Override
    public Completion complete(CompletionRequest request) {
        try {
            return http.post()
                    .uri("/completions")
                    .header(HttpHeaders.ACCEPT, ACCEPT)
                    .body(request)
                    .exchange((_, response) -> {
                        if (response.getStatusCode().isError()) {
                            throw response.createException();
                        }
                        var type = response.getHeaders().getContentType();
                        return type != null && MediaType.TEXT_EVENT_STREAM.isCompatibleWith(type)
                                ? read(response.getBody())
                                : response.bodyTo(Completion.class);
                    });
        } catch (RestClientResponseException e) {
            var problem = e.getResponseBodyAs(ProblemDetail.class);
            var message = problem == null || problem.getDetail() == null ? e.getMessage() : problem.getDetail();
            throw failure(message, e.getStatusCode().value(), e);
        } catch (ResourceAccessException e) {
            throw new LlmException("LLM gateway not reachable: " + e.getMessage(), true, e);
        }
    }

    private static LlmException failure(String message, int status, Throwable cause) {
        return status == HttpStatus.PAYMENT_REQUIRED.value()
                ? LlmException.budgetUsedUp(message, cause)
                : new LlmException(message, status == HttpStatus.SERVICE_UNAVAILABLE.value(), cause);
    }

    /** Reads up to the last event, which holds the answer or the failure. */
    private Completion read(InputStream body) {
        var lastData = new AtomicLong(System.nanoTime());
        var silent = new AtomicBoolean();
        var watchdog = Thread.ofVirtual().name("llm-idle").start(() -> closeWhenSilent(body, lastData, silent));
        var heard = new FilterInputStream(body) {

            @Override
            public int read() throws IOException {
                int read = super.read();
                lastData.set(System.nanoTime());
                return read;
            }

            @Override
            public int read(byte[] bytes, int offset, int length) throws IOException {
                int read = super.read(bytes, offset, length);
                lastData.set(System.nanoTime());
                return read;
            }
        };
        IOException broken = null;
        try {
            var lines = new BufferedReader(new InputStreamReader(heard, StandardCharsets.UTF_8));
            String event = null;
            var data = new StringBuilder();
            for (var line = lines.readLine(); line != null; line = lines.readLine()) {
                if (line.startsWith("event:")) {
                    event = line.substring(6).strip();
                } else if (line.startsWith("data:")) {
                    data.append(line.substring(5).strip());
                } else if (line.isEmpty() && event != null) {
                    return end(event, data.toString());
                }
            }
        } catch (IOException e) {
            broken = e;
        } finally {
            watchdog.interrupt();
        }
        if (silent.get()) {
            throw new LlmException("The LLM gateway sent nothing for " + idleTimeout.toSeconds() + " s", true, broken);
        }
        throw new LlmException("The connection to the LLM gateway ended without an answer", true, broken);
    }

    /** Closing the body ends a read that waits for data. */
    private void closeWhenSilent(InputStream body, AtomicLong lastData, AtomicBoolean silent) {
        try {
            for (long left = idleTimeout.toNanos();
                    left > 0;
                    left = lastData.get() + idleTimeout.toNanos() - System.nanoTime()) {
                Thread.sleep(Duration.ofNanos(left));
            }
            silent.set(true);
            body.close();
        } catch (InterruptedException | IOException e) {
            // The call is over, or its connection is already gone.
        }
    }

    private static Completion end(String event, String data) {
        try {
            if (event.equals("completion")) {
                return JsonMapper.shared().readValue(data, Completion.class);
            }
            if (event.equals("problem")) {
                var problem = JsonMapper.shared().readTree(data);
                var status = problem.path("status").asInt();
                var message = problem.path("detail").asString("The LLM gateway answered " + status);
                throw failure(message, status, null);
            }
        } catch (JacksonException e) {
            throw new LlmException("The answer of the LLM gateway cannot be read", true, e);
        }
        throw new LlmException("The LLM gateway sent an unknown event: " + event, true, null);
    }
}
