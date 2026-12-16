package dev.asf.execution.adapter.docker;

import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.io.IOException;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Drives containers through the command line of Docker or Podman. A container has no network, no
 * privileges and a read-only system; only the workspace and /tmp are writable, and both live in memory. It
 * ends by itself when its lifetime is over, so nothing has to clean up after a crash.
 */
public class DockerRuntime implements ContainerRuntime {

    public record Limits(String memory, String cpus, int processes, String workspaceSize, Duration lifetime) {}

    private static final String BASE_LABEL = "dev.asf.base-commit";
    private static final Duration MARGIN = Duration.ofSeconds(30);

    private final String cli;
    private final Limits limits;

    public DockerRuntime(String cli, Limits limits) {
        this.cli = cli;
        this.limits = limits;
    }

    /** Whether the container tool, and for Docker its daemon, answers. */
    public boolean answers() {
        try {
            must(Duration.ofSeconds(5), "version");
            return true;
        } catch (SandboxFailure e) {
            return false;
        }
    }

    @Override
    public void start(String name, String image, String baseCommit) {
        // Generous, because the first start may have to download the image.
        must(
                Duration.ofMinutes(10),
                "run", "--detach", "--rm", "--init",
                "--name", name,
                "--label", BASE_LABEL + "=" + baseCommit,
                "--network", "none",
                "--cap-drop", "ALL",
                "--security-opt", "no-new-privileges",
                "--user", "1000:1000",
                "--read-only",
                "--tmpfs", "/workspace:rw,exec,nosuid,mode=1777,size=" + limits.workspaceSize(),
                "--tmpfs", "/tmp:rw,exec,nosuid,mode=1777,size=" + limits.workspaceSize(),
                "--memory", limits.memory(),
                "--cpus", limits.cpus(),
                "--pids-limit", "" + limits.processes(),
                "--env", "HOME=/tmp",
                "--entrypoint", "sleep",
                image,
                "" + limits.lifetime().toSeconds());
        must(MARGIN, "exec", name, "mkdir", WORKSPACE);
    }

    @Override
    public Optional<String> baseCommit(String name) {
        // "ps" succeeds when nothing matches, which tells a missing container from a broken runtime.
        var found = must(MARGIN, "ps", "--filter", "name=^" + name + "$", "--format", "{{.Names}}");
        if (found.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(must(
                        MARGIN, "inspect", "--type", "container",
                        "--format", "{{index .Config.Labels \"" + BASE_LABEL + "\"}}", name)
                .strip());
    }

    @Override
    public void upload(String name, Path directory) {
        var pack = new ProcessBuilder("tar", "-C", directory.toString(), "-cf", "-", ".")
                .redirectError(Redirect.DISCARD);
        var unpack = new ProcessBuilder(cli, "exec", "-i", name, "tar", "-C", WORKSPACE, "-xf", "-")
                .redirectOutput(Redirect.DISCARD)
                .redirectError(Redirect.DISCARD);
        List<Process> processes = List.of();
        try {
            processes = ProcessBuilder.startPipeline(List.of(pack, unpack));
            for (var process : processes) {
                if (!process.waitFor(10, TimeUnit.MINUTES) || process.exitValue() != 0) {
                    throw new SandboxFailure(
                            Reason.UNAVAILABLE, "Could not copy the repository; it may not fit in the workspace");
                }
            }
        } catch (IOException e) {
            throw new SandboxFailure(Reason.UNAVAILABLE, "Could not copy the repository", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SandboxFailure(Reason.UNAVAILABLE, "Interrupted", e);
        } finally {
            processes.forEach(Process::destroyForcibly);
        }
    }

    @Override
    public ProgramResult run(String name, Program command) {
        var seconds = Math.max(1, command.timeout().toSeconds());
        var arguments = new ArrayList<>(List.of(
                cli, "exec", "-i", "--workdir", WORKSPACE, name, "timeout", "-k", "5", "" + seconds));
        arguments.addAll(command.arguments());
        var output = Processes.run(
                arguments, Map.of(), command.stdin(), Duration.ofSeconds(seconds).plus(MARGIN), command.maxOutputBytes());
        if (output.exitCode() != 0 && baseCommit(name).isEmpty()) {
            throw new SandboxFailure(Reason.LOST, "The sandbox no longer exists");
        }
        // 124 is what "timeout" returns; 137 means it had to kill the command.
        var timedOut = output.exitCode() == 124 || output.exitCode() == 137;
        return new ProgramResult(output.exitCode(), output.stdout(), output.stderr(), output.truncated(), timedOut);
    }

    @Override
    public void remove(String name) {
        if (baseCommit(name).isPresent()) {
            must(MARGIN, "rm", "--force", name);
        }
    }

    private String must(Duration timeout, String... arguments) {
        var command = new ArrayList<>(List.of(cli));
        command.addAll(List.of(arguments));
        var output = Processes.run(command, Map.of(), null, timeout, 100_000);
        if (output.exitCode() != 0) {
            throw new SandboxFailure(
                    Reason.UNAVAILABLE, "%s %s failed: %s".formatted(cli, arguments[0], output.stderr().strip()));
        }
        return output.stdout();
    }
}
