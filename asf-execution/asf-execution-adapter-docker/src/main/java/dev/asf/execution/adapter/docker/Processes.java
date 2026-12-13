package dev.asf.execution.adapter.docker;

import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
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

    record Output(int exitCode, String stdout, String stderr, boolean truncated) {}

    private Processes() {}

    static Output run(List<String> command, Map<String, String> environment, String stdin, Duration timeout, int max) {
        var builder = new ProcessBuilder(command);
        builder.environment().putAll(environment);
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var process = builder.start();
            try {
                threads.submit(() -> {
                    try (var in = process.getOutputStream()) {
                        if (stdin != null) {
                            in.write(stdin.getBytes(StandardCharsets.UTF_8));
                        }
                    } catch (IOException _) {
                        // The program may finish without reading all of its input.
                    }
                });
                var stdout = threads.submit(() -> capture(process.getInputStream(), max));
                var stderr = threads.submit(() -> capture(process.getErrorStream(), max));
                if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new SandboxException(Reason.UNAVAILABLE, command.getFirst() + " did not answer in time");
                }
                return new Output(
                        process.exitValue(),
                        stdout.get().text(),
                        stderr.get().text(),
                        stdout.get().truncated() || stderr.get().truncated());
            } finally {
                process.destroyForcibly();
            }
        } catch (IOException | ExecutionException e) {
            throw new SandboxException(Reason.UNAVAILABLE, "Could not run " + command.getFirst(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SandboxException(Reason.UNAVAILABLE, "Interrupted", e);
        }
    }

    record Captured(String text, boolean truncated) {}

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
            head.write(tail, 0, (int) beyondHead);
            return new Captured(head.toString(StandardCharsets.UTF_8), false);
        }
        int start = (int) (beyondHead % tail.length);
        var end = new ByteArrayOutputStream();
        end.write(tail, start, tail.length - start);
        end.write(tail, 0, start);
        return new Captured(
                head.toString(StandardCharsets.UTF_8)
                        + "\n[... %d bytes omitted ...]\n".formatted(beyondHead - tail.length)
                        + end.toString(StandardCharsets.UTF_8),
                true);
    }
}
