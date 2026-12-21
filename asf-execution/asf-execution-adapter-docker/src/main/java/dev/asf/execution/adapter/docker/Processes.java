package dev.asf.execution.adapter.docker;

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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Runs programs on the host without a shell, and never keeps more output than asked for. */
final class Processes {

    record Output(int exitCode, Captured out, Captured err) {

        String stdout() {
            return out.text();
        }

        String stderr() {
            return err.text();
        }

        boolean truncated() {
            return out.truncated() || err.truncated();
        }
    }

    private Processes() {}

    static Output run(List<String> command, Map<String, String> environment, String stdin, Duration timeout, int max) {
        var bytes = stdin == null ? null : stdin.getBytes(StandardCharsets.UTF_8);
        return run(command, environment, bytes, timeout, max);
    }

    static Output run(List<String> command, Map<String, String> environment, byte[] stdin, Duration timeout, int max) {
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
    record Captured(byte[] head, byte[] tail, long omitted) {

        boolean truncated() {
            return omitted > 0;
        }

        /** Everything that was kept, without a sign of what is missing: only whole if not truncated. */
        byte[] bytes() {
            var bytes = Arrays.copyOf(head, head.length + tail.length);
            System.arraycopy(tail, 0, bytes, head.length, tail.length);
            return bytes;
        }

        /** For people and agents: says how much is missing. */
        String text() {
            if (!truncated()) {
                return new String(bytes(), StandardCharsets.UTF_8);
            }
            return new String(head, StandardCharsets.UTF_8)
                    + "\n[... %d bytes omitted ...]\n".formatted(omitted)
                    + new String(tail, StandardCharsets.UTF_8);
        }
    }

    /** Keeps the beginning and the end: a build log tells most in its last lines. */
    static Captured capture(InputStream in, int max) throws IOException {
        var head = new ByteArrayOutputStream();
        var tail = new byte[max - max / 2];
        long total = 0;
        var buffer = new byte[8192];
        for (int read; (read = in.read(buffer)) >= 0; ) {
            for (int i = 0; i < read; i++, total++) {
                if (total < max / 2) {
                    head.write(buffer[i]);
                } else {
                    tail[(int) ((total - max / 2) % tail.length)] = buffer[i];
                }
            }
        }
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
