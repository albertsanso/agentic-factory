package dev.asf.llmgateway.rest;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Turns the response of a call into an event stream if the call is not over after the first interval, and keeps the
 * connection busy with a comment line in each interval. A second thread writes these, so that the call stays on the
 * thread of the request. If it cannot write, the caller is gone: it interrupts the call.
 */
class EventStream {

    private final HttpServletResponse response;
    private final Duration interval;
    private final Thread call = Thread.currentThread();
    private final Thread heartbeats;

    /** Covers every write and the fields below. */
    private final Lock lock = new ReentrantLock();

    private boolean over;
    private boolean started;
    private boolean callerGone;

    EventStream(HttpServletResponse response, Duration interval) {
        this.response = response;
        this.interval = interval;
        this.heartbeats = Thread.ofVirtual().name("heartbeats").start(this::beat);
    }

    /**
     * Ends the heartbeats, on the thread of the call, when the call is over. Clears the interrupt that they may have
     * set, as the server may use the thread again. True if the response is a stream by now.
     */
    boolean end() {
        lock.lock();
        try {
            over = true;
            if (callerGone) {
                Thread.interrupted();
            }
            return started;
        } finally {
            lock.unlock();
            heartbeats.interrupt();
        }
    }

    /** The last event of the stream; {@code json} must be one line. Only after {@link #end}. */
    void send(String event, String json) {
        lock.lock();
        try {
            if (!callerGone) {
                write("event: " + event + "\ndata: " + json + "\n\n");
            }
        } catch (IOException e) {
            // Nobody waits for it any more.
        } finally {
            lock.unlock();
        }
    }

    private void beat() {
        try {
            while (true) {
                Thread.sleep(interval);
                lock.lock();
                try {
                    if (over) {
                        return;
                    }
                    if (!started) {
                        start();
                    }
                    write(": heartbeat\n\n");
                } catch (IOException | RuntimeException e) {
                    callerGone = true;
                    call.interrupt();
                    return;
                } finally {
                    lock.unlock();
                }
            }
        } catch (InterruptedException e) {
            // The call is over.
        }
    }

    private void start() {
        started = true;
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/event-stream");
        // So that proxies pass each heartbeat on at once.
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Accel-Buffering", "no");
    }

    private void write(String text) throws IOException {
        response.getOutputStream().write(text.getBytes(StandardCharsets.UTF_8));
        response.flushBuffer();
    }
}
