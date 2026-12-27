package dev.asf.execution.adapter.docker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.process.SandboxEgressContract;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

/**
 * Sandboxes with an allow-list, on real containers of the tool that ASF_CONTAINER_CLI names. It builds the image of
 * the proxy from the jar of this build.
 */
class SandboxEgressIT extends SandboxEgressContract {

    private static final String IMAGE = "docker.io/library/maven:3-eclipse-temurin-25";
    private static final String PROXY_IMAGE = "localhost/asf-test/egress-proxy:it";
    private static final String ORIGIN = "asf-test-origin";
    private static final String CLI = cli();

    /** One runtime for all, as in the process: it holds the cursors. */
    private static final DockerRuntime RUNTIME =
            new DockerRuntime(CLI, new Limits("256m", "1", 100, "64m", Duration.ofMinutes(10)), PROXY_IMAGE, isolation());

    @Override
    protected ContainerRuntime runtime() {
        return RUNTIME;
    }

    @Override
    protected String image() {
        return IMAGE;
    }

    @Override
    protected void prepare() throws Exception {
        buildProxyImage();
    }

    /** A container on the outbound network, which has a private address and is known there by name. */
    @Override
    protected String anotherServer() throws Exception {
        host(repository, CLI, "rm", "--force", ORIGIN);
        host(repository, CLI, "run", "--detach", "--rm", "--name", ORIGIN, "--network", DockerRuntime.OUTBOUND_NETWORK, IMAGE, "sleep", "300");
        return ORIGIN + ":8443";
    }

    @Override
    protected void assertNothingLeftOf(SandboxKey id) throws Exception {
        assertFalse(networks().contains(id.toString()));
        assertEquals("", host(repository, CLI, "ps", "--all", "--filter", "name=" + id, "--format", "{{.Names}}").strip());
    }

    @AfterAll
    static void removeOrigin() throws Exception {
        new ProcessBuilder(CLI, "rm", "--force", ORIGIN).start().waitFor();
    }

    @Test
    void endedSandboxesLeaveNoNetworkAfterTheNextStart() throws Exception {
        var id = create(List.of("registry.test"));
        var network = id.toString();
        assertTrue(networks().contains(network));
        // As if their lifetime had ended: the containers remove themselves, the network stays.
        host(repository, CLI, "rm", "--force", id + "-egress", id.toString());
        assertTrue(networks().contains(network));

        create(List.of("registry.test"));

        assertFalse(networks().contains(network), networks().toString());
    }

    private List<String> networks() throws Exception {
        return host(repository, CLI, "network", "ls", "--format", "{{.Name}}").lines().toList();
    }

    private static void buildProxyImage() throws Exception {
        Path jar;
        try (var files = Files.list(Path.of("../asf-execution-egress-proxy/target"))) {
            jar = files.filter(f -> f.getFileName().toString().matches("asf-execution-egress-proxy-.*\\.jar"))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("The proxy jar is not built; run ./mvnw verify with -am"));
        }
        var context = Files.createTempDirectory("asf-proxy-image-");
        Files.copy(jar, context.resolve("app.jar"));
        // Any image with a Java runtime will do for a test; the sandbox image is already there.
        Files.writeString(context.resolve("Containerfile"), "FROM " + IMAGE + "\nCOPY app.jar /app/app.jar\n");
        host(context, CLI, "build", "--file", "Containerfile", "--tag", PROXY_IMAGE, ".");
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

    /** Isolated only when a runtime for that is named, as most machines have none. */
    private static DockerRuntime.Isolation isolation() {
        var runtime = System.getenv("ASF_SANDBOX_RUNTIME");
        return runtime == null || runtime.isBlank()
                ? DockerRuntime.Isolation.sharedKernel()
                : DockerRuntime.Isolation.ownKernel(runtime);
    }
}
