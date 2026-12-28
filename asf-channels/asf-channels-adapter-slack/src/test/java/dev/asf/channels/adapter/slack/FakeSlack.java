package dev.asf.channels.adapter.slack;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Slack on this machine: the few methods of the Web API that the factory calls, and Socket Mode over a WebSocket of its
 * own. It keeps what it got, and lets a test press buttons and submit dialogs.
 */
public class FakeSlack implements AutoCloseable {

    public static final String TEAM = "T0FAKE";
    public static final String BOT_TOKEN = "xoxb-fake-bot-token";
    public static final String APP_TOKEN = "xapp-fake-app-token";

    /** One call of the Web API. */
    public record Call(String method, JsonNode body) {}

    /** A message as it says now. {@code account} is who it was sent to. */
    public record Message(String account, String channel, String ts, String text, JsonNode blocks) {

        /** The headline of the message. */
        public String headline() {
            return blocks.path(0).path("text").path("text").asString("");
        }

        /** The value of the button with this action, or null if the message has none. */
        public String button(String action) {
            for (var block : blocks) {
                for (var element : block.path("elements")) {
                    if (action.equals(element.path("action_id").asString(""))) {
                        return element.path("value").asString("");
                    }
                }
            }
            return null;
        }
    }

    private final JsonMapper json = new JsonMapper();
    private final HttpServer http;
    private final ServerSocket sockets;
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final Map<String, Message> messages = new LinkedHashMap<>();
    private final Map<String, JsonNode> acknowledgements = new ConcurrentHashMap<>();
    private final Map<String, JsonNode> openedViews = new ConcurrentHashMap<>();
    private final Map<String, JsonNode> updatedViews = new ConcurrentHashMap<>();
    private final Map<String, String> errors = new ConcurrentHashMap<>();
    private final List<Connection> connections = new CopyOnWriteArrayList<>();
    private final AtomicInteger ids = new AtomicInteger();
    private volatile boolean outage;
    private volatile int rateLimited;

    public FakeSlack() {
        this(0);
    }

    /** At {@code port}, or at a free one if it is 0. */
    public FakeSlack(int port) {
        try {
            http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
            http.createContext("/api/", this::handle);
            http.start();
            sockets = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
            Thread.ofVirtual().start(this::accept);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public String url() {
        return "http://127.0.0.1:" + http.getAddress().getPort() + "/api/";
    }

    /** While it lasts, nothing answers and no connection holds. */
    public void outage(boolean on) {
        outage = on;
        if (on) {
            drop();
        }
    }

    /** The next call of this method is refused with this error. */
    public void refuse(String method, String error) {
        errors.put(method, error);
    }

    /** The next call is answered with 429 and this many seconds. */
    public void rateLimit(int seconds) {
        rateLimited = seconds;
    }

    public List<Call> calls() {
        return List.copyOf(calls);
    }

    public List<Call> calls(String method) {
        return calls.stream().filter(call -> call.method().equals(method)).toList();
    }

    /** The messages to this member, oldest first. */
    public synchronized List<Message> messages(String account) {
        return messages.values().stream().filter(m -> m.account().equals(account)).toList();
    }

    public synchronized List<Message> messages() {
        return new ArrayList<>(messages.values());
    }

    public int connections() {
        return (int) connections.stream().filter(Connection::open).count();
    }

    /** Asks the factory to reconnect, as Slack does every few hours. */
    public void askToReconnect() {
        connections.stream().filter(Connection::open).forEach(c -> c.send("""
                {"type":"disconnect","reason":"refresh_requested"}"""));
    }

    /** Breaks the connections without a word. */
    public void drop() {
        connections.forEach(Connection::close);
    }

    // ---------------------------------------------------------------------------------------- what people do

    /** Presses a button of a message and returns the trigger of the dialog that may follow. */
    public String press(String account, String action, String value) {
        return press(account, TEAM, action, value);
    }

    public String press(String account, String team, String action, String value) {
        var trigger = "trigger-" + ids.incrementAndGet();
        interact(Map.of(
                "type", "block_actions",
                "team", Map.of("id", team),
                "user", Map.of("id", account, "team_id", team),
                "trigger_id", trigger,
                "actions", List.of(Map.of("action_id", action, "value", value))));
        return trigger;
    }

    /** Submits the dialog that was opened for a trigger and returns the ID of the view. */
    public String submit(String account, String trigger, String comment) {
        var view = openedViews.get(trigger);
        var values = comment == null
                ? Map.of()
                : Map.of("comment", Map.of("comment", Map.of("type", "plain_text_input", "value", comment)));
        var id = "V" + ids.incrementAndGet();
        interact(Map.of(
                "type", "view_submission",
                "team", Map.of("id", TEAM),
                "user", Map.of("id", account, "team_id", TEAM),
                "view", Map.of(
                        "id", id,
                        "callback_id", view.path("callback_id").asString(""),
                        "private_metadata", view.path("private_metadata").asString(""),
                        "state", Map.of("values", values))));
        return id;
    }

    /** Sends an envelope as it is, so that a test can send one twice. */
    public void envelope(String envelopeId, Object payload) {
        // The factory may still be connecting.
        var connection = await(
                () -> connections.stream().filter(Connection::open).reduce((_, last) -> last).orElse(null),
                "a connection of the factory");
        connection.send(json.writeValueAsString(Map.of(
                "envelope_id", envelopeId, "type", "interactive", "payload", payload,
                "accepts_response_payload", true)));
    }

    private void interact(Object payload) {
        envelope(UUID.randomUUID().toString(), payload);
    }

    public JsonNode openedView(String trigger) {
        return await(() -> openedViews.get(trigger), "a dialog for " + trigger);
    }

    /** What the dialog says after it was submitted. */
    public JsonNode updatedView(String viewId) {
        return await(() -> updatedViews.get(viewId), "the outcome in " + viewId);
    }

    public JsonNode acknowledgement(String envelopeId) {
        return await(() -> acknowledgements.get(envelopeId), "the acknowledgement of " + envelopeId);
    }

    public static <T> T await(Supplier<T> what, String description) {
        var end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (true) {
            var found = what.get();
            if (found != null) {
                return found;
            }
            if (System.nanoTime() > end) {
                throw new AssertionError("Waited for " + description);
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }
    }

    // ---------------------------------------------------------------------------------------- the web api

    private void handle(HttpExchange exchange) throws IOException {
        var method = exchange.getRequestURI().getPath().substring("/api/".length());
        var request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (outage) {
            answer(exchange, 503, "{}");
            return;
        }
        var token = method.equals("apps.connections.open") ? APP_TOKEN : BOT_TOKEN;
        if (!("Bearer " + token).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            answer(exchange, 200, "{\"ok\":false,\"error\":\"invalid_auth\"}");
            return;
        }
        if (rateLimited > 0) {
            exchange.getResponseHeaders().add("Retry-After", String.valueOf(rateLimited));
            rateLimited = 0;
            answer(exchange, 429, "{\"ok\":false,\"error\":\"ratelimited\"}");
            return;
        }
        var body = json.readTree(request);
        var error = errors.remove(method);
        if (error != null) {
            answer(exchange, 200, json.writeValueAsString(Map.of("ok", false, "error", error)));
            return;
        }
        // Kept after the errors: what counts is what Slack took.
        var result = new LinkedHashMap<String, Object>();
        result.put("ok", true);
        switch (method) {
            case "auth.test" -> result.put("team_id", TEAM);
            case "apps.connections.open" -> result.put("url", "ws://127.0.0.1:" + sockets.getLocalPort() + "/link");
            case "chat.postMessage" -> {
                var account = body.path("channel").asString("");
                var ts = "1700000000." + ids.incrementAndGet();
                put(new Message(account, "D" + account, ts, body.path("text").asString(""), body.path("blocks")));
                result.put("channel", "D" + account);
                result.put("ts", ts);
            }
            case "chat.update" -> {
                var channel = body.path("channel").asString("");
                put(new Message(
                        channel.substring(1), channel, body.path("ts").asString(""), body.path("text").asString(""),
                        body.path("blocks")));
            }
            case "views.open" -> openedViews.put(body.path("trigger_id").asString(""), body.path("view"));
            case "views.update" -> updatedViews.put(body.path("view_id").asString(""), body.path("view"));
            default -> {
                result.put("ok", false);
                result.put("error", "unknown_method");
            }
        }
        calls.add(new Call(method, body));
        answer(exchange, 200, json.writeValueAsString(result));
    }

    private synchronized void put(Message message) {
        messages.put(message.channel() + " " + message.ts(), message);
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    // ---------------------------------------------------------------------------------------- socket mode

    private void accept() {
        while (!sockets.isClosed()) {
            try {
                var socket = sockets.accept();
                Thread.ofVirtual().start(() -> serve(socket));
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket socket) {
        try (socket) {
            var in = new DataInputStream(socket.getInputStream());
            String key = null;
            for (var line = line(in); !line.isEmpty(); line = line(in)) {
                if (line.toLowerCase().startsWith("sec-websocket-key:")) {
                    key = line.substring(line.indexOf(':') + 1).strip();
                }
            }
            if (outage || key == null) {
                return;
            }
            var accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                    .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
            socket.getOutputStream().write(("""
                    HTTP/1.1 101 Switching Protocols\r
                    Upgrade: websocket\r
                    Connection: Upgrade\r
                    Sec-WebSocket-Accept: %s\r
                    \r
                    """.formatted(accept)).getBytes(StandardCharsets.US_ASCII));
            var connection = new Connection(socket);
            connections.add(connection);
            connection.send("{\"type\":\"hello\"}");
            read(connection, in);
        } catch (IOException e) {
            // The other side went away.
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private void read(Connection connection, DataInputStream in) throws IOException {
        while (true) {
            var first = in.readUnsignedByte();
            var second = in.readUnsignedByte();
            long length = second & 0x7F;
            if (length == 126) {
                length = in.readUnsignedShort();
            } else if (length == 127) {
                length = in.readLong();
            }
            var mask = new byte[4];
            in.readFully(mask);
            var payload = new byte[(int) length];
            in.readFully(payload);
            for (int i = 0; i < payload.length; i++) {
                payload[i] ^= mask[i % 4];
            }
            switch (first & 0x0F) {
                case 0x1 -> {
                    var message = json.readTree(new String(payload, StandardCharsets.UTF_8));
                    acknowledgements.put(message.path("envelope_id").asString(""), message);
                }
                case 0x8 -> {
                    connection.close();
                    return;
                }
                case 0x9 -> connection.frame(0xA, payload);
                default -> {}
            }
        }
    }

    private static String line(DataInputStream in) throws IOException {
        var line = new StringBuilder();
        for (var next = in.readUnsignedByte(); next != '\n'; next = in.readUnsignedByte()) {
            if (next != '\r') {
                line.append((char) next);
            }
        }
        return line.toString();
    }

    private static final class Connection {

        private final Socket socket;
        private final OutputStream out;

        Connection(Socket socket) throws IOException {
            this.socket = socket;
            this.out = socket.getOutputStream();
        }

        boolean open() {
            return !socket.isClosed();
        }

        void send(String text) {
            try {
                frame(0x1, text.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                close();
            }
        }

        synchronized void frame(int opcode, byte[] payload) throws IOException {
            out.write(0x80 | opcode);
            if (payload.length < 126) {
                out.write(payload.length);
            } else if (payload.length < 65536) {
                out.write(126);
                out.write(payload.length >> 8);
                out.write(payload.length & 0xFF);
            } else {
                out.write(127);
                for (int shift = 56; shift >= 0; shift -= 8) {
                    out.write((int) (((long) payload.length >> shift) & 0xFF));
                }
            }
            out.write(payload);
            out.flush();
        }

        void close() {
            try {
                socket.close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    @Override
    public void close() {
        http.stop(0);
        drop();
        try {
            sockets.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
