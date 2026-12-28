package dev.asf.channels.adapter.slack;

import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The connection over which Slack sends what people do, so that no address of the factory is exposed. It is replaced
 * when Slack asks, and with growing delays after a failure.
 */
public class SocketMode implements AutoCloseable {

    private static final Duration FIRST_DELAY = Duration.ofSeconds(1);
    private static final Duration LONGEST_DELAY = Duration.ofMinutes(1);
    private static final Duration PING = Duration.ofSeconds(30);
    /** Without a sign of life for this long, the connection counts as broken. */
    private static final Duration SILENCE = Duration.ofSeconds(90);
    private static final Logger log = LoggerFactory.getLogger(SocketMode.class);

    private final SlackApi api;
    private final SlackInteractions interactions;
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("slack-socket").daemon().factory());
    private final ExecutorService handlers = Executors.newVirtualThreadPerTaskExecutor();

    private volatile Connection current;
    private volatile String team;
    private volatile boolean closed;
    private Duration delay = FIRST_DELAY;
    private boolean connecting;

    public SocketMode(SlackApi api, SlackInteractions interactions) {
        this.api = api;
        this.interactions = interactions;
    }

    /** Returns at once: a Slack that does not answer does not stop the start of the factory. */
    public void start() {
        scheduler.execute(this::connect);
        scheduler.scheduleWithFixedDelay(this::watch, PING.toMillis(), PING.toMillis(), TimeUnit.MILLISECONDS);
    }

    public boolean connected() {
        var connection = current;
        return connection != null && connection.greeted && !connection.socket.isInputClosed();
    }

    /** Runs on the scheduler only. */
    private void connect() {
        if (closed || connecting) {
            return;
        }
        connecting = true;
        try {
            team = api.team();
            var connection = new Connection();
            connection.socket = api.http()
                    .newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(15))
                    .buildAsync(api.openConnection(), connection)
                    .get(20, TimeUnit.SECONDS);
            var old = current;
            current = connection;
            connecting = false;
            if (old != null) {
                old.close();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            connecting = false;
            var next = e instanceof dev.asf.channels.core.ChatFailure failure && failure.retryAfter() != null
                    ? failure.retryAfter()
                    : delay;
            log.warn("No connection to Slack, trying again in {}s: {}", next.toSeconds(),
                    e instanceof dev.asf.channels.core.ChatFailure ? e.getMessage() : e.getClass().getSimpleName());
            later(next);
            delay = delay.multipliedBy(2).compareTo(LONGEST_DELAY) > 0 ? LONGEST_DELAY : delay.multipliedBy(2);
        }
    }

    private void later(Duration wait) {
        if (!closed) {
            scheduler.schedule(this::connect, wait.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private void watch() {
        var connection = current;
        if (connection == null) {
            return;
        }
        if (System.nanoTime() - connection.heard > SILENCE.toNanos()) {
            log.warn("The connection to Slack is silent, replacing it");
            lost(connection);
        } else {
            connection.socket.sendPing(ByteBuffer.allocate(0));
        }
    }

    /** The connection broke without Slack saying so. */
    private void lost(Connection connection) {
        connection.socket.abort();
        if (current == connection) {
            current = null;
            later(delay);
        }
    }

    @Override
    public void close() {
        closed = true;
        var connection = current;
        if (connection != null) {
            connection.close();
        }
        scheduler.shutdownNow();
        handlers.shutdown();
    }

    private final class Connection implements WebSocket.Listener {

        private final StringBuilder text = new StringBuilder();
        private volatile WebSocket socket;
        private volatile long heard = System.nanoTime();
        private volatile boolean greeted;
        /** One send at a time: the socket refuses a second one. */
        private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);

        private synchronized void send(String message) {
            sending = sending.exceptionally(_ -> null).thenCompose(_ -> socket.sendText(message, true));
        }

        private void close() {
            synchronized (this) {
                sending = sending.exceptionally(_ -> null)
                        .thenCompose(_ -> socket.sendClose(WebSocket.NORMAL_CLOSURE, ""));
            }
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            socket = webSocket;
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            heard = System.nanoTime();
            text.append(data);
            if (last) {
                var message = text.toString();
                text.setLength(0);
                try {
                    received(message);
                } catch (RuntimeException e) {
                    log.warn("A message of Slack could not be read: {}", e.getClass().getSimpleName());
                }
            }
            webSocket.request(1);
            return null;
        }

        private void received(String message) {
            var envelope = api.json().readTree(message);
            var type = envelope.path("type").asString("");
            if (type.equals("hello")) {
                greeted = true;
                scheduler.execute(() -> delay = FIRST_DELAY);
                return;
            }
            if (type.equals("disconnect")) {
                // The new connection first: Slack closes this one by itself.
                log.debug("Slack asks to reconnect: {}", envelope.path("reason").asString(""));
                scheduler.execute(SocketMode.this::connect);
                return;
            }
            var envelopeId = envelope.path("envelope_id").asString("");
            if (envelopeId.isEmpty()) {
                return;
            }
            var payload = envelope.path("payload");
            var interactive = type.equals("interactive");
            var acknowledgement = new LinkedHashMap<String, Object>();
            acknowledgement.put("envelope_id", envelopeId);
            var answer = interactive ? interactions.immediateAnswer(payload) : null;
            if (answer != null) {
                acknowledgement.put("payload", answer);
            }
            send(api.json().writeValueAsString(acknowledgement));
            if (interactive) {
                var workspace = team;
                handlers.execute(() -> {
                    try {
                        interactions.handle(payload, workspace);
                    } catch (RuntimeException e) {
                        log.error("What somebody did in Slack could not be handled", e);
                    }
                });
            }
        }

        @Override
        public CompletionStage<?> onPong(WebSocket webSocket, ByteBuffer message) {
            heard = System.nanoTime();
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPing(WebSocket webSocket, ByteBuffer message) {
            heard = System.nanoTime();
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            greeted = false;
            scheduler.execute(() -> {
                if (current == this) {
                    current = null;
                    later(delay);
                }
            });
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            greeted = false;
            scheduler.execute(() -> {
                if (current == this) {
                    log.warn("The connection to Slack broke: {}", error.getClass().getSimpleName());
                    current = null;
                    later(delay);
                }
            });
        }
    }
}
