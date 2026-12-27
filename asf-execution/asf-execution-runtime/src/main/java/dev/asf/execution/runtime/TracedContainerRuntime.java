package dev.asf.execution.runtime;

import dev.asf.execution.core.domain.model.Application;
import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.ApplicationResponse;
import java.time.Duration;
import dev.asf.execution.core.domain.model.RawResult;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** A span for each command in a sandbox: how it exited and how much it wrote, not what. */
class TracedContainerRuntime implements ContainerRuntime {

    private final ContainerRuntime containers;
    private final Spans spans;

    TracedContainerRuntime(ContainerRuntime containers, Spans spans) {
        this.containers = containers;
        this.spans = spans;
    }

    @Override
    public void start(String name, String image, String baseCommit, List<String> egress) {
        containers.start(name, image, baseCommit, egress);
    }

    @Override
    public void startPreview(
            String name, String image, String baseCommit, List<String> egress, Application application) {
        containers.startPreview(name, image, baseCommit, egress, application);
    }

    /** Untraced: a preview makes many, and none says more than its start. */
    @Override
    public ApplicationResponse request(String name, ApplicationRequest request) {
        return containers.request(name, request);
    }

    @Override
    public List<EgressRecord> egress(String name) {
        return containers.egress(name);
    }

    @Override
    public Optional<String> baseCommit(String name) {
        return containers.baseCommit(name);
    }

    @Override
    public void upload(String name, Path directory) {
        containers.upload(name, directory);
    }

    @Override
    public ProgramResult run(String name, Program command) {
        try (var span = spans.open(Telemetry.COMMAND_SPAN)) {
            try {
                var result = containers.run(name, command);
                span.set(Telemetry.EXIT_CODE, (long) result.exitCode())
                        .set(Telemetry.OUTPUT_SIZE, size(result.stdout()) + size(result.stderr()));
                return result;
            } catch (RuntimeException e) {
                span.fail(e);
                throw e;
            }
        }
    }

    @Override
    public RawResult runRaw(String name, List<String> command, byte[] stdin, Duration timeout, int maxOutputBytes) {
        try (var span = spans.open(Telemetry.COMMAND_SPAN)) {
            try {
                var result = containers.runRaw(name, command, stdin, timeout, maxOutputBytes);
                span.set(Telemetry.EXIT_CODE, (long) result.exitCode())
                        .set(Telemetry.OUTPUT_SIZE, result.stdout().length + size(result.stderr()));
                return result;
            } catch (RuntimeException e) {
                span.fail(e);
                throw e;
            }
        }
    }

    @Override
    public void remove(String name) {
        containers.remove(name);
    }

    @Override
    public boolean answers() {
        return containers.answers();
    }

    private static long size(String output) {
        return output.getBytes(StandardCharsets.UTF_8).length;
    }
}
