package dev.asf.e2e;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Stands between the LLM gateway and the real Messages API, so that a test cannot spend more than its limit.
 * A request is forwarded only if the cost so far plus the highest possible cost of this request stays within
 * it. Requests and answers pass unchanged, and no header or body is ever logged. The only other request it
 * forwards is the renewal of a sign-in, which is free: the SDK sends that to the same address as messages.
 */
class MeteredClaude implements AutoCloseable {

    // Prices in billionths of a dollar per token, rounded up: every model counts at the rates of Claude Opus 5,
    // the most expensive one that answers. Checked on 2026-12-13 against
    // https://platform.claude.com/docs/en/about-claude/pricing
    private static final long INPUT = 5_000;
    private static final long CACHE_WRITE_5_MINUTES = 6_250;
    private static final long CACHE_WRITE_1_HOUR = 10_000;
    private static final long CACHE_READ = 500;
    private static final long OUTPUT = 25_000;

    /** The configured model and the ones the API may fall back to. */
    private static final Set<String> MODELS = Set.of("claude-opus-5-5", "claude-opus-5", "claude-opus-4-8");

    /** Headers of one connection, which must not be copied to another. */
    private static final Set<String> NOT_FORWARDED =
            Set.of("connection", "content-length", "expect", "host", "upgrade", "transfer-encoding", "accept-encoding");

    /** What was answered and billed so far. {@code inputTokens} holds only those that the cache did not serve. */
    record Totals(
            int calls,
            long inputTokens,
            long cacheWriteTokens,
            long cacheReadTokens,
            long outputTokens,
            BigDecimal cost,
            List<String> models) {}

    private final JsonMapper json = new JsonMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final HttpServer server;
    private final String upstream;
    private final long limit;

    // Guarded by this.
    private long spent;
    private long reserved;
    private int calls;
    private long inputTokens;
    private long cacheWriteTokens;
    private long cacheReadTokens;
    private long outputTokens;
    private final Set<String> models = new LinkedHashSet<>();
    private String unknownModel;

    MeteredClaude(String upstream, BigDecimal limit) throws IOException {
        this.upstream = upstream;
        this.limit = limit.movePointRight(9).longValueExact();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", this::handle);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    synchronized Totals totals() {
        return new Totals(
                calls,
                inputTokens,
                cacheWriteTokens,
                cacheReadTokens,
                outputTokens,
                dollars(spent),
                List.copyOf(models));
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            var path = exchange.getRequestURI().getPath();
            if (path.equals("/v1/oauth/token")) {
                passThrough(exchange);
                return;
            }
            if (!path.equals("/v1/messages")) {
                reject(exchange, 404, "not_found_error", "Only /v1/messages and /v1/oauth/token are forwarded");
                return;
            }
            var body = exchange.getRequestBody().readAllBytes();
            var request = json.readTree(body);
            var maxTokens = request.path("max_tokens").asLong(0);
            var model = request.path("model").asString("");
            if (!request.path("stream").asBoolean(false) || maxTokens <= 0 || !MODELS.contains(model)) {
                reject(exchange, 400, "invalid_request_error",
                        "Only streaming requests with max_tokens to a model with a known price are forwarded");
                return;
            }
            // One token per two bytes, all of them written to the cache, and the longest possible answer.
            var highest = (body.length + 1L) / 2 * CACHE_WRITE_5_MINUTES + maxTokens * OUTPUT;
            var refusal = reserve(highest);
            if (refusal != null) {
                log(refusal);
                reject(exchange, 400, "invalid_request_error", refusal);
                return;
            }
            forward(exchange, body, highest);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Null if the request may be sent, otherwise why not. */
    private synchronized String reserve(long highest) {
        if (unknownModel != null) {
            return "Stopped: an answer came from " + unknownModel + ", which has no known price";
        }
        if (spent + reserved + highest > limit) {
            return "Cost limit of $%s reached: $%s spent, and this request could cost $%s"
                    .formatted(dollars(limit), dollars(spent), dollars(highest));
        }
        reserved += highest;
        return null;
    }

    private void forward(HttpExchange exchange, byte[] body, long highest) throws IOException, InterruptedException {
        var meter = new Meter();
        // Until the answer tells otherwise, the request may have cost all that was reserved.
        var cost = highest;
        try {
            HttpResponse<InputStream> response;
            try {
                response = send(exchange, body);
            } catch (ConnectException e) {
                cost = 0;
                reject(exchange, 502, "api_error", "The API cannot be reached");
                return;
            }
            try (var answer = response.body()) {
                copyHeaders(response, exchange);
                if (response.statusCode() != 200) {
                    // Errors are not billed.
                    cost = 0;
                    answer(exchange, response.statusCode(), answer.readAllBytes());
                    return;
                }
                relay(exchange, answer, meter);
            }
        } finally {
            if (meter.started) {
                // An answer that broke off, or one of an unknown model, is charged at least as reserved.
                cost = meter.complete() && meter.unknownModel == null
                        ? meter.cost()
                        : Math.max(highest, meter.cost());
            }
            settle(highest, cost, meter);
        }
    }

    private void passThrough(HttpExchange exchange) throws IOException, InterruptedException {
        HttpResponse<InputStream> response;
        try {
            response = send(exchange, exchange.getRequestBody().readAllBytes());
        } catch (ConnectException e) {
            reject(exchange, 502, "api_error", "The API cannot be reached");
            return;
        }
        try (var answer = response.body()) {
            copyHeaders(response, exchange);
            answer(exchange, response.statusCode(), answer.readAllBytes());
        }
    }

    private HttpResponse<InputStream> send(HttpExchange exchange, byte[] body)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(upstream + exchange.getRequestURI()))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        exchange.getRequestHeaders().forEach((name, values) -> {
            if (!NOT_FORWARDED.contains(name.toLowerCase(Locale.ROOT))) {
                values.forEach(value -> request.header(name, value));
            }
        });
        return client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
    }

    private static void copyHeaders(HttpResponse<?> from, HttpExchange to) {
        from.headers().map().forEach((name, values) -> {
            if (!name.startsWith(":") && !NOT_FORWARDED.contains(name.toLowerCase(Locale.ROOT))) {
                values.forEach(value -> to.getResponseHeaders().add(name, value));
            }
        });
    }

    private static void answer(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        exchange.getResponseBody().write(body);
    }

    /**
     * Streams the answer to the gateway event by event and reads it on the way. The first events are held back
     * until the model is known, so that an answer without a price can still be turned into an error.
     */
    private void relay(HttpExchange exchange, InputStream answer, Meter meter) throws IOException {
        var input = new BufferedInputStream(answer);
        var held = new ByteArrayOutputStream();
        var event = new ByteArrayOutputStream();
        OutputStream output = null;
        var listening = true;
        String line;
        while ((line = readLine(input, event)) != null) {
            if (line.startsWith("data:")) {
                meter.read(json.readTree(line.substring("data:".length())));
            }
            if (!line.isBlank()) {
                continue;
            }
            if (meter.unknownModel != null) {
                break;
            }
            event.writeTo(held);
            event.reset();
            if (!meter.started || !listening) {
                continue;
            }
            try {
                if (output == null) {
                    exchange.sendResponseHeaders(200, 0);
                    output = exchange.getResponseBody();
                }
                held.writeTo(output);
                output.flush();
            } catch (IOException e) {
                // The gateway gave up. The API still bills the answer, so it is read to its end.
                listening = false;
            }
            held.reset();
        }
        if (meter.unknownModel != null) {
            var message = "No known price for " + meter.unknownModel;
            log(message);
            if (output == null) {
                reject(exchange, 400, "invalid_request_error", message);
            } else {
                output.write(("event: error\ndata: " + error("api_error", message) + "\n\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
        } else if (output == null && listening) {
            reject(exchange, 502, "api_error", "The API sent no message");
        }
    }

    /** The next line without its end, or null at the end of the stream. Its bytes are added to {@code event}. */
    private static String readLine(InputStream input, ByteArrayOutputStream event) throws IOException {
        var line = new ByteArrayOutputStream();
        int next;
        while ((next = input.read()) != -1) {
            event.write(next);
            if (next == '\n') {
                return line.toString(StandardCharsets.UTF_8).stripTrailing();
            }
            line.write(next);
        }
        return null;
    }

    private synchronized void settle(long highest, long cost, Meter meter) {
        reserved -= highest;
        spent += cost;
        if (meter.unknownModel != null) {
            unknownModel = meter.unknownModel;
        }
        if (meter.started) {
            calls++;
            models.addAll(meter.models);
            for (var attempt : meter.attempts()) {
                inputTokens += attempt.path("input_tokens").asLong(0);
                cacheWriteTokens += attempt.path("cache_creation_input_tokens").asLong(0);
                cacheReadTokens += attempt.path("cache_read_input_tokens").asLong(0);
                outputTokens += attempt.path("output_tokens").asLong(0);
            }
        }
        log("Request cost $%s, $%s of $%s spent".formatted(dollars(cost), dollars(spent), dollars(limit)));
    }

    /** What one streamed answer says about who wrote it and what it used. */
    private class Meter {

        private final ObjectNode usage = json.createObjectNode();
        private final Set<String> models = new LinkedHashSet<>();
        private boolean started;
        private boolean finalUsage;
        private boolean stopped;
        private String unknownModel;

        void read(JsonNode data) {
            switch (data.path("type").asString("")) {
                case "message_start" -> {
                    started = true;
                    answeredBy(data.path("message").path("model").asString(""));
                    add(data.path("message").path("usage"));
                }
                case "content_block_start" -> {
                    var block = data.path("content_block");
                    if (block.path("type").asString("").equals("fallback")) {
                        answeredBy(block.path("to").path("model").asString(""));
                    }
                }
                case "message_delta" -> {
                    finalUsage = data.path("usage").has("output_tokens");
                    add(data.path("usage"));
                }
                case "message_stop" -> stopped = true;
                default -> {}
            }
        }

        private void answeredBy(String model) {
            if (MODELS.contains(model)) {
                models.add(model);
            } else {
                unknownModel = model;
            }
        }

        /** Later figures replace earlier ones, because the API counts up. */
        private void add(JsonNode latest) {
            latest.properties().forEach(field -> {
                if (!field.getValue().isNull()) {
                    usage.set(field.getKey(), field.getValue());
                }
            });
            // An attempt need not name its model: then it is the one that the message names.
            latest.path("iterations").forEach(attempt -> {
                if (attempt.hasNonNull("model")) {
                    answeredBy(attempt.path("model").asString(""));
                }
            });
        }

        boolean complete() {
            return finalUsage && stopped;
        }

        /**
         * With fallback, {@code usage} covers only the attempt that answered, and {@code iterations} lists every
         * attempt, the refused ones included.
         */
        List<JsonNode> attempts() {
            var iterations = usage.path("iterations");
            return iterations.isArray() && !iterations.isEmpty()
                    ? iterations.valueStream().toList()
                    : List.of(usage);
        }

        long cost() {
            var all = attempts().stream().mapToLong(MeteredClaude::price).sum();
            return Math.max(all, price(usage));
        }
    }

    private static long price(JsonNode usage) {
        var written = usage.path("cache_creation_input_tokens").asLong(0);
        var writtenForAnHour = usage.path("cache_creation").path("ephemeral_1h_input_tokens").asLong(0);
        return usage.path("input_tokens").asLong(0) * INPUT
                + writtenForAnHour * CACHE_WRITE_1_HOUR
                + Math.max(0, written - writtenForAnHour) * CACHE_WRITE_5_MINUTES
                + usage.path("cache_read_input_tokens").asLong(0) * CACHE_READ
                + usage.path("output_tokens").asLong(0) * OUTPUT;
    }

    private void reject(HttpExchange exchange, int status, String type, String message) throws IOException {
        var bytes = error(type, message).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private String error(String type, String message) {
        return json.writeValueAsString(Map.of("type", "error", "error", Map.of("type", type, "message", message)));
    }

    private static BigDecimal dollars(long billionths) {
        return BigDecimal.valueOf(billionths, 9).stripTrailingZeros();
    }

    /** Costs and limits only: headers and bodies hold the credential and the conversation. */
    private static void log(String message) {
        System.out.println("MeteredClaude: " + message);
    }

    @Override
    public void close() {
        server.stop(0);
        client.close();
    }
}
