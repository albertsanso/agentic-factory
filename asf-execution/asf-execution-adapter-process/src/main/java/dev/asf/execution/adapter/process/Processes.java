package dev.asf.execution.adapter.process;

import java.util.Arrays;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Runs programs on the host without a shell, and never keeps more output than asked for. */
public final class Processes {

    public record Output(int exitCode, Captured out, Captured err) {

        public String stdout() {
            return out.text();
        }

        public String stderr() {
            return err.text();
        }

        public boolean truncated() {
            return out.truncated() || err.truncated();
        }
    }

    private Processes() {}

    public static Output run(List<String> command, Map<String, String> environment, String stdin, Duration timeout, int max) {
        var bytes = stdin == null ? null : stdin.getBytes(StandardCharsets.UTF_8);
        return run(command, environment, bytes, timeout, max);
    }

    public static Output run(List<String> command, Map<String, String> environment, byte[] stdin, Duration timeout, int max) {
        var builder = new ProcessBuilder(command);
        builder.environment().putAll(environment);
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var process = builder.start();
            try {
                threads.submit(() -> {
                    try (var in = process.getOutputStream()) {
                        if (stdin != null) {
                            in.write(stdin);
                        }
                    } catch (IOException _) {
                        // The program may finish without reading all of its input.
                    }
                });
                var stdout = threads.submit(() -> capture(process.getInputStream(), max));
                var stderr = threads.submit(() -> capture(process.getErrorStream(), max));
                if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new SandboxFailure(Reason.UNAVAILABLE, command.getFirst() + " did not answer in time");
                }
                return new Output(process.exitValue(), stdout.get(), stderr.get());
            } finally {
                process.destroyForcibly();
            }
        } catch (IOException | ExecutionException e) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not run " + command.getFirst(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SandboxFailure(Reason.UNAVAILABLE, "Interrupted", e);
        }
    }

    /** The beginning and the end of an output, and how many bytes between them were not kept. */
    public record Captured(byte[] head, byte[] tail, long omitted) {

        public boolean truncated() {
            return omitted > 0;
        }

        /** Everything that was kept, without a sign of what is missing: only whole if not truncated. */
        public byte[] bytes() {
            var bytes = Arrays.copyOf(head, head.length + tail.length);
            System.arraycopy(tail, 0, bytes, head.length, tail.length);
            return bytes;
        }

        /** For people and agents: says how much is missing. */
        public String text() {
            if (!truncated()) {
                return new String(bytes(), StandardCharsets.UTF_8);
            }
            return new String(head, StandardCharsets.UTF_8)
                    + "\n[... %d bytes omitted ...]\n".formatted(omitted)
                    + new String(tail, StandardCharsets.UTF_8);
        }
    }

    /**
     * What a program printed before an end marker on each of its outputs, and the rest of the marker's line on standard
     * output. Without both markers the output is not whole and {@code end} is empty; {@code exitCode} and the
     * outputs then are those of the program as it ended.
     */
    public record Marked(Optional<String> end, int exitCode, Captured out, Captured err) {}

    /**
     * Runs a program until both of its outputs hold a line that starts with {@code marker}, and then ends it, without
     * waiting for it to end by itself. What is before the line, without the line break in front of it, is the output.
     *
     * @throws SandboxFailure if neither the markers nor the end of the program arrive in time
     */
    public static Marked runToMarker(
            List<String> command,
            Map<String, String> environment,
            InputStream stdin,
            String marker,
            Duration timeout,
            int max) {
        var builder = new ProcessBuilder(command);
        builder.environment().putAll(environment);
        var deadline = System.nanoTime() + timeout.toNanos();
        Process process = null;
        try {
            process = builder.start();
            var running = process;
            Thread.startVirtualThread(() -> feed(running, stdin));
            var out = read(running.getInputStream(), marker, max);
            var err = read(running.getErrorStream(), marker, max);
            var stdout = out.get(remaining(deadline), TimeUnit.NANOSECONDS);
            var stderr = err.get(remaining(deadline), TimeUnit.NANOSECONDS);
            if (stdout.line() != null && stderr.line() != null) {
                return new Marked(Optional.of(stdout.line()), 0, stdout.before(), stderr.before());
            }
            if (!running.waitFor(remaining(deadline), TimeUnit.NANOSECONDS)) {
                throw new TimeoutException();
            }
            return new Marked(Optional.empty(), running.exitValue(), stdout.before(), stderr.before());
        } catch (TimeoutException e) {
            throw new SandboxFailure(Reason.UNAVAILABLE, command.getFirst() + " did not answer in time", e);
        } catch (IOException | ExecutionException e) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not run " + command.getFirst(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SandboxFailure(Reason.UNAVAILABLE, "Interrupted", e);
        } finally {
            if (process != null) {
                process.destroyForcibly();
            }
        }
    }

    private static long remaining(long deadline) {
        return Math.max(0, deadline - System.nanoTime());
    }

    private static void feed(Process process, InputStream stdin) {
        try (var in = process.getOutputStream()) {
            if (stdin != null) {
                stdin.transferTo(in);
            }
        } catch (IOException _) {
            // The program may finish without reading all of its input.
        }
    }

    /** {@code line} is what follows the marker on its line, or null if the output ended without such a line. */
    private record Section(Captured before, String line) {}

    private static Future<Section> read(InputStream in, String marker, int max) {
        var result = new CompletableFuture<Section>();
        Thread.startVirtualThread(() -> {
            try {
                result.complete(section(in, marker, max));
            } catch (IOException | RuntimeException e) {
                result.completeExceptionally(e);
            }
        });
        return result;
    }

    /** Reads up to the first line break after "\n" and the marker; the two may arrive in any number of pieces. */
    static Section section(InputStream in, String marker, int max) throws IOException {
        var needle = ("\n" + marker).getBytes(StandardCharsets.UTF_8);
        var collector = new Collector(max);
        var held = new byte[0];
        var buffer = new byte[65536];
        for (int read; (read = in.read(buffer)) >= 0; ) {
            var data = Arrays.copyOf(held, held.length + read);
            System.arraycopy(buffer, 0, data, held.length, read);
            var found = indexOf(data, needle);
            if (found < 0) {
                // The end of this piece can be the start of the marker.
                var keep = Math.min(data.length, needle.length - 1);
                collector.write(data, 0, data.length - keep);
                held = Arrays.copyOfRange(data, data.length - keep, data.length);
                continue;
            }
            collector.write(data, 0, found);
            var line = new ByteArrayOutputStream();
            var at = found + needle.length;
            while (true) {
                for (; at < data.length; at++) {
                    if (data[at] == '\n') {
                        return new Section(collector.captured(), line.toString(StandardCharsets.UTF_8).strip());
                    }
                    line.write(data[at]);
                }
                var more = in.read(buffer);
                if (more < 0) {
                    return new Section(collector.captured(), null);
                }
                data = Arrays.copyOf(buffer, more);
                at = 0;
            }
        }
        collector.write(held, 0, held.length);
        return new Section(collector.captured(), null);
    }

    private static int indexOf(byte[] data, byte[] needle) {
        outer:
        for (var i = 0; i <= data.length - needle.length; i++) {
            for (var j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    /** Keeps the beginning and the end: a build log tells most in its last lines. */
    static Captured capture(InputStream in, int max) throws IOException {
        var collector = new Collector(max);
        var buffer = new byte[8192];
        for (int read; (read = in.read(buffer)) >= 0; ) {
            collector.write(buffer, 0, read);
        }
        return collector.captured();
    }

    /** Takes output piece by piece and keeps no more than {@code max} bytes of it. */
    private static final class Collector {

        private final int max;
        private final ByteArrayOutputStream head = new ByteArrayOutputStream();
        private final byte[] tail;
        private long total;

        Collector(int max) {
            this.max = max;
            this.tail = new byte[max - max / 2];
        }

        void write(byte[] buffer, int offset, int length) {
            for (var i = offset; i < offset + length; i++, total++) {
                if (total < max / 2) {
                    head.write(buffer[i]);
                } else {
                    tail[(int) ((total - max / 2) % tail.length)] = buffer[i];
                }
            }
        }

        Captured captured() {
            long beyondHead = total - head.size();
            if (beyondHead <= tail.length) {
                return new Captured(head.toByteArray(), Arrays.copyOf(tail, (int) beyondHead), 0);
            }
            int start = (int) (beyondHead % tail.length);
            var end = new byte[tail.length];
            System.arraycopy(tail, start, end, 0, tail.length - start);
            System.arraycopy(tail, 0, end, tail.length - start, start);
            return new Captured(head.toByteArray(), end, beyondHead - tail.length);
        }
    }
}
