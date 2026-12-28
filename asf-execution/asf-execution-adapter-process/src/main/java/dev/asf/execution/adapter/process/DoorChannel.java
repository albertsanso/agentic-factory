package dev.asf.execution.adapter.process;

import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.ApplicationResponse;
import dev.asf.execution.core.domain.model.Header;
import dev.asf.execution.egress.Frames;
import dev.asf.execution.egress.Frames.Frame;
import dev.asf.execution.egress.Frames.Type;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The one command that stays open into the door of a sandbox, such as {@code exec -i}, with the requests that go over
 * it. Once it breaks, the open requests fail and the channel is of no more use: {@link #isOpen} says so, and the next
 * request needs a new one. Nothing is ever sent twice.
 */
public final class DoorChannel implements AutoCloseable {

    /** How long to wait for the door, which itself gives an application that says nothing 60 seconds. */
    private static final Duration ANSWER_TIMEOUT = Duration.ofSeconds(75);
    private static final Frame BROKEN = Frames.error(0, "The connection to the door broke");

    private final Process process;
    private final OutputStream out;
    private final AtomicInteger numbers = new AtomicInteger();
    private final ConcurrentHashMap<Integer, BlockingQueue<Frame>> open = new ConcurrentHashMap<>();
    private volatile boolean broken;

    private DoorChannel(Process process) {
        this.process = process;
        this.out = process.getOutputStream();
        Thread.ofVirtual().start(this::receive);
        Thread.ofVirtual().start(() -> {
            try (var errors = process.getErrorStream()) {
                errors.transferTo(OutputStream.nullOutputStream());
            } catch (IOException _) {
                // Nothing that is said there matters.
            }
        });
    }

    /** {@code command} runs a door: what it reads and writes are its frames. */
    public static DoorChannel open(List<String> command) {
        try {
            return new DoorChannel(new ProcessBuilder(command).start());
        } catch (IOException e) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not reach the door", e);
        }
    }

    public boolean isOpen() {
        return !broken && process.isAlive();
    }

    public ApplicationResponse request(ApplicationRequest request) {
        var id = numbers.incrementAndGet();
        var frames = new LinkedBlockingQueue<Frame>();
        open.put(id, frames);
        try {
            if (broken) {
                throw unavailable("The connection to the door broke");
            }
            var headers = request.headers().stream().map(h -> new Frames.Header(h.name(), h.value())).toList();
            var body = request.body();
            send(Frames.request(id, new Frames.RequestHead(request.method(), request.path(), headers, body.length)));
            for (var at = 0; at < body.length; at += Frames.PART_BYTES) {
                send(new Frame(Type.DATA, id, Arrays.copyOfRange(body, at, Math.min(body.length, at + Frames.PART_BYTES))));
            }
            send(Frame.of(Type.END, id));
            var head = take(id, frames);
            if (head.type() != Type.HEAD) {
                throw unavailable(head.type() == Type.ERROR ? Frames.errorMessage(head) : "The door answered wrongly");
            }
            var answer = Frames.responseHead(head);
            return new ApplicationResponse(
                    answer.status(),
                    answer.headers().stream().map(h -> new Header(h.name(), h.value())).toList(),
                    new Body(id, frames));
        } catch (IOException e) {
            drop(id);
            throw unavailable("The connection to the door broke");
        } catch (RuntimeException e) {
            drop(id);
            throw e;
        }
    }

    private static SandboxFailure unavailable(String message) {
        return new SandboxFailure(Reason.UNAVAILABLE, message);
    }

    private synchronized void send(Frame frame) throws IOException {
        try {
            Frames.write(out, frame);
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    private Frame take(int id, BlockingQueue<Frame> frames) throws IOException {
        try {
            var frame = frames.poll(ANSWER_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (frame == null) {
                drop(id);
                throw new IOException("The door did not answer in time");
            }
            return frame;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }

    /** Ends a request that is not read to its end. */
    private void drop(int id) {
        if (open.remove(id) != null && !broken) {
            try {
                send(Frame.of(Type.CANCEL, id));
            } catch (IOException _) {
                // The channel is closed then, and the door ends the request with it.
            }
        }
    }

    private void receive() {
        try {
            var in = new BufferedInputStream(process.getInputStream());
            for (var frame = Frames.read(in); frame != null; frame = Frames.read(in)) {
                var frames = open.get(frame.request());
                if (frames != null) {
                    frames.add(frame);
                }
            }
        } catch (IOException _) {
            // Ends like the end of the stream.
        } finally {
            close();
        }
    }

    @Override
    public void close() {
        broken = true;
        process.destroyForcibly();
        open.values().forEach(frames -> frames.add(BROKEN));
    }

    /** The parts of one answer. The door gets credit for what was read, so it sends no more than is taken. */
    private final class Body extends InputStream {

        private final int id;
        private final BlockingQueue<Frame> frames;
        private byte[] part = new byte[0];
        private int at;
        private boolean ended;
        private boolean closed;

        private Body(int id, BlockingQueue<Frame> frames) {
            this.id = id;
            this.frames = frames;
        }

        @Override
        public int read() throws IOException {
            var one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] target, int offset, int length) throws IOException {
            if (closed) {
                throw new IOException("The answer is closed");
            }
            if (length == 0) {
                return 0;
            }
            while (at == part.length) {
                if (ended) {
                    return -1;
                }
                var frame = take(id, frames);
                switch (frame.type()) {
                    case DATA -> {
                        part = frame.payload();
                        at = 0;
                    }
                    case END -> {
                        ended = true;
                        open.remove(id);
                        return -1;
                    }
                    default -> {
                        ended = true;
                        open.remove(id);
                        throw new IOException(Frames.errorMessage(frame));
                    }
                }
            }
            var count = Math.min(length, part.length - at);
            System.arraycopy(part, at, target, offset, count);
            at += count;
            if (at == part.length && !broken) {
                send(Frames.credit(id, part.length));
            }
            return count;
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                if (!ended) {
                    drop(id);
                }
            }
        }
    }
}
