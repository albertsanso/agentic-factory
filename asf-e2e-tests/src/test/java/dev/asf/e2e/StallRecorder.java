package dev.asf.e2e;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Writes down what this machine is doing if it is not closed in time, to show what holds up work that should be
 * over: the programs that run, what the container tool says, and the threads of the processes of the factory. The
 * files are in {@code target}, end with {@code .log} and so are kept by CI when the build fails. It never fails a
 * test, and each command has a limit of its own, as one that does not answer may be what holds the work up.
 */
final class StallRecorder implements AutoCloseable {

    private final Path file;
    private final String cli;
    private final Map<String, Long> processes;
    private final Duration limit;
    private final Thread thread;
    private final CountDownLatch closing = new CountDownLatch(1);

    /** {@code name} is part of the names of the files. */
    StallRecorder(String name, Factory factory, Duration delay) {
        this(Path.of("target", "stall-" + name + ".log"), factory.cli(), factory.pids(), delay, Duration.ofSeconds(10));
    }

    StallRecorder(Path file, String cli, Map<String, Long> processes, Duration delay, Duration limit) {
        this.file = file;
        this.cli = cli;
        this.processes = new TreeMap<>(processes);
        this.limit = limit;
        // A platform thread: it has to run whatever keeps others from running.
        this.thread = Thread.ofPlatform().name("stall-recorder").daemon().start(() -> recordAfter(delay));
    }

    private void recordAfter(Duration delay) {
        try {
            if (closing.await(delay.toMillis(), TimeUnit.MILLISECONDS)) {
                return;
            }
            Files.writeString(file, "Not done after %s, at %s%n".formatted(delay, Instant.now()));
            // Where each process waits in the kernel, and since when it runs.
            record("ps", "-eo", "pid,ppid,stat,wchan:32,etime,args");
            record(cli, "ps", "--all", "--no-trunc");
            record(cli, "events", "--since", "2m", "--until", "0s");
            for (var process : processes.entrySet()) {
                // Unlike a dump on SIGQUIT, this one has the virtual threads, which feed and read the programs.
                var threads = Path.of(file.toString().replaceFirst("\\.log$", "-" + process.getKey() + "-threads.log"));
                record(
                        Path.of(System.getProperty("java.home"), "bin", "jcmd").toString(),
                        "" + process.getValue(),
                        "Thread.dump_to_file",
                        "-overwrite",
                        threads.toAbsolutePath().toString());
            }
            // Last, as it can be long. It is empty for Podman, which has no daemon, and for a user who may not read it.
            record("journalctl", "--no-pager", "--since", "-3min", "--unit", "docker", "--unit", "containerd");
            System.err.println("Work is held up; what the machine was doing is in " + file.toAbsolutePath());
        } catch (IOException | RuntimeException e) {
            System.err.println("Could not record what holds up the work: " + e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Output goes straight to the file, so that a program that stays cannot hold this thread. */
    private void record(String... command) throws IOException, InterruptedException {
        var started = Instant.now();
        write("%n== %s  %s%n".formatted(started, String.join(" ", command)));
        Process process;
        try {
            process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null")))
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(file.toFile()))
                    .start();
        } catch (IOException e) {
            write("-- could not start: %s%n".formatted(e.getMessage()));
            return;
        }
        try {
            var ended = process.waitFor(limit.toMillis(), TimeUnit.MILLISECONDS);
            var millis = Duration.between(started, Instant.now()).toMillis();
            write(ended
                    ? "-- exit code %d after %d ms%n".formatted(process.exitValue(), millis)
                    : "-- NO ANSWER after %d ms%n".formatted(millis));
        } finally {
            process.destroyForcibly();
        }
    }

    private void write(String text) throws IOException {
        Files.writeString(file, text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /** Waits for a recording that has begun, so that it is complete before the processes are stopped. */
    @Override
    public void close() throws InterruptedException {
        closing.countDown();
        thread.join();
    }
}
