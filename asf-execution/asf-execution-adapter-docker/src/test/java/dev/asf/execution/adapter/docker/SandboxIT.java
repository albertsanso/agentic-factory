package dev.asf.execution.adapter.docker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.process.SandboxContract;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Uses real containers, of the tool that ASF_CONTAINER_CLI names. Without it: Docker, or Podman if that is
 * what is installed.
 */
class SandboxIT extends SandboxContract {

    private static final String IMAGE = "docker.io/library/maven:3-eclipse-temurin-25";

    @Override
    protected ContainerRuntime runtime(Duration lifetime) {
        return new DockerRuntime(cli(), new Limits("256m", "1", 100, "64m", lifetime), isolation());
    }

    @Override
    protected String image() {
        return IMAGE;
    }

    @Override
    protected boolean isolatesKernels() {
        return isolation().ownsKernel();
    }

    @Override
    protected String kernelOfTheMachine(SandboxKey id) throws Exception {
        return info(cli().endsWith("docker") ? "{{.KernelVersion}}" : "{{.Host.Kernel}}");
    }

    @Test
    void refusesARuntimeThatIsOnlyAnotherNameForTheUsualOne() throws Exception {
        var usual = info(cli().endsWith("docker") ? "{{.DefaultRuntime}}" : "{{.Host.OCIRuntime.Name}}");

        assertRefused(new DockerRuntime(cli(), limits(), DockerRuntime.Isolation.ownKernel(usual)), "kernel of the host");
    }

    @Test
    void refusesARuntimeThatDoesNotExist() throws Exception {
        var missing = DockerRuntime.Isolation.ownKernel("asf-no-such-runtime");

        assertRefused(new DockerRuntime(cli(), limits(), missing), "with its own kernel");
    }

    @Test
    void refusesASandboxWhoseHostNamesNoKernel(@TempDir Path tools) throws Exception {
        // The container tool, but silent about its host.
        var silent = tools.resolve("podman".equals(Path.of(cli()).getFileName().toString()) ? "podman" : "docker");
        Files.writeString(silent, "#!/bin/sh\n[ \"$1\" = info ] && exit 0\nexec " + cli() + " \"$@\"\n");
        assertTrue(silent.toFile().setExecutable(true));
        var usual = info(cli().endsWith("docker") ? "{{.DefaultRuntime}}" : "{{.Host.OCIRuntime.Name}}");

        assertRefused(
                new DockerRuntime(silent.toString(), limits(), DockerRuntime.Isolation.ownKernel(usual)),
                "cannot be checked");
    }

    /** No sandbox starts, the message says why, and nothing is left, so that nothing was uploaded either. */
    private void assertRefused(DockerRuntime runtime, String reason) throws Exception {
        var name = "asf-test-refused-" + UUID.randomUUID();

        var failure = assertThrows(SandboxFailure.class, () -> runtime.start(name, IMAGE, head(), List.of()));

        assertEquals(Reason.UNAVAILABLE, failure.reason());
        assertTrue(failure.getMessage().contains(reason), failure.getMessage());
        assertEquals("", host(cli(), "ps", "--all", "--filter", "name=" + name, "--format", "{{.Names}}").strip());
    }

    private static Limits limits() {
        return new Limits("256m", "1", 100, "64m", Duration.ofMinutes(10));
    }

    private static String info(String format) throws Exception {
        return host(cli(), "info", "--format", format).strip();
    }

    private static String cli() {
        var forced = System.getenv("ASF_CONTAINER_CLI");
        if (forced == null || forced.isBlank()) {
            return installed("docker") ? "docker" : "podman";
        }
        if (!installed(forced)) {
            throw new IllegalStateException("ASF_CONTAINER_CLI names '" + forced + "', which is not installed");
        }
        return forced;
    }

    private static boolean installed(String program) {
        return Stream.of(System.getenv("PATH").split(":"))
                .anyMatch(directory -> Files.isExecutable(Path.of(directory).resolve(program)));
    }

    private static String host(String... command) throws Exception {
        var process = new ProcessBuilder(command).directory(Path.of(".").toFile()).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor());
        return output;
    }

    /** Isolated only when a runtime for that is named, as most machines have none. */
    private static DockerRuntime.Isolation isolation() {
        var runtime = System.getenv("ASF_SANDBOX_RUNTIME");
        return runtime == null || runtime.isBlank()
                ? DockerRuntime.Isolation.sharedKernel()
                : DockerRuntime.Isolation.ownKernel(runtime);
    }
}
