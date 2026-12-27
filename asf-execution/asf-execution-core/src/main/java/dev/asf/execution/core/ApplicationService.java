package dev.asf.execution.core;

import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.ApplicationResponse;
import dev.asf.execution.core.domain.model.ApplicationStart;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.model.StartedApplication;
import dev.asf.execution.core.domain.model.StartedApplication.Outcome;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Runs the application of a sandbox and passes requests to it. */
public class ApplicationService {

    /** The largest body of a request. */
    public static final int MAX_REQUEST_BYTES = 20 * 1024 * 1024;
    /** The requests that a sandbox has open at once. */
    public static final int MAX_OPEN_REQUESTS = 16;

    static final Duration MAX_START_TIMEOUT = Duration.ofMinutes(10);
    private static final Duration COMMAND_TIMEOUT = Duration.ofSeconds(30);
    private static final int MAX_OUTPUT_BYTES = 20_000;

    /**
     * Starts $@ and returns. Its output goes to a file, which a loop beside it cuts to its end when it grows past 1 MB,
     * and which holds the exit code of the command once it has ended.
     */
    private static final String START = """
            log=/tmp/asf-application.log
            rm -f /tmp/asf-application.exit
            : > "$log"
            (
                "$@" >> "$log" 2>&1 < /dev/null &
                application=$!
                while kill -0 "$application" 2>/dev/null; do
                    if [ "$(wc -c < "$log")" -gt 1048576 ]; then
                        tail -c 524288 "$log" > "$log.end" && cat "$log.end" > "$log"
                        rm -f "$log.end"
                    fi
                    sleep 1
                done
                wait "$application"
                echo $? > /tmp/asf-application.exit
            ) > /dev/null 2>&1 < /dev/null &
            """;

    private final ContainerRuntime containers;
    private final Duration pause;
    /** The open requests of each sandbox that has some. */
    private final ConcurrentHashMap<String, Integer> open = new ConcurrentHashMap<>();

    public ApplicationService(ContainerRuntime containers) {
        this(containers, Duration.ofMillis(500));
    }

    ApplicationService(ContainerRuntime containers, Duration pause) {
        this.containers = containers;
        this.pause = pause;
    }

    public StartedApplication start(SandboxKey key, ApplicationStart start) {
        if (start.command().isEmpty()) {
            throw new SandboxFailure(Reason.REJECTED, "An application needs a command that starts it");
        }
        if (start.ready() == null || !start.ready().startsWith("/")) {
            throw new SandboxFailure(Reason.REJECTED, "The path that answers when ready must begin with a slash");
        }
        var timeout = start.timeout() == null || start.timeout().compareTo(MAX_START_TIMEOUT) > 0
                ? MAX_START_TIMEOUT
                : start.timeout();
        var name = key.toString();
        var command = new ArrayList<>(List.of("sh", "-c", START, "sh"));
        command.addAll(start.command());
        var launched = run(name, command);
        if (launched.exitCode() != 0) {
            throw new SandboxFailure(Reason.REJECTED, "Could not start the application: " + launched.stderr());
        }
        var deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            var ended = run(name, List.of("cat", "/tmp/asf-application.exit"));
            if (ended.exitCode() == 0 && !ended.stdout().isBlank()) {
                return new StartedApplication(Outcome.ENDED, Integer.parseInt(ended.stdout().strip()), output(name));
            }
            if (answers(name, start.ready())) {
                return new StartedApplication(Outcome.READY, null, output(name));
            }
            if (System.nanoTime() >= deadline) {
                return new StartedApplication(Outcome.NOT_READY, null, output(name));
            }
            try {
                Thread.sleep(pause);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SandboxFailure(Reason.UNAVAILABLE, "Interrupted", e);
            }
        }
    }

    private boolean answers(String name, String path) {
        try (var response = containers.request(name, new ApplicationRequest("GET", path, List.of(), null))) {
            return response.status() < 400;
        } catch (SandboxFailure e) {
            // Not listening yet is what an application that starts does.
            if (e.reason() == Reason.UNAVAILABLE) {
                return false;
            }
            throw e;
        }
    }

    private String output(String name) {
        return run(name, List.of("tail", "-c", "" + MAX_OUTPUT_BYTES, "/tmp/asf-application.log")).stdout();
    }

    private ProgramResult run(String name, List<String> command) {
        return containers.run(name, new Program(command, null, COMMAND_TIMEOUT, MAX_OUTPUT_BYTES * 2));
    }

    /** The answer counts as open until its body is closed. */
    public ApplicationResponse request(SandboxKey key, ApplicationRequest request) {
        if (request.body().length > MAX_REQUEST_BYTES) {
            throw new SandboxFailure(
                    Reason.REJECTED, "The body of the request is larger than " + MAX_REQUEST_BYTES + " bytes");
        }
        var name = key.toString();
        if (open.merge(name, 1, Integer::sum) > MAX_OPEN_REQUESTS) {
            done(name);
            throw new SandboxFailure(
                    Reason.UNAVAILABLE, "The sandbox has " + MAX_OPEN_REQUESTS + " requests open already");
        }
        try {
            var response = containers.request(name, request);
            return new ApplicationResponse(response.status(), response.headers(), counted(response.body(), name));
        } catch (RuntimeException e) {
            done(name);
            throw e;
        }
    }

    private void done(String name) {
        open.computeIfPresent(name, (_, count) -> count > 1 ? count - 1 : null);
    }

    private InputStream counted(InputStream body, String name) {
        var closed = new AtomicBoolean();
        return new FilterInputStream(body) {
            @Override
            public void close() throws IOException {
                if (closed.compareAndSet(false, true)) {
                    done(name);
                }
                super.close();
            }
        };
    }
}
