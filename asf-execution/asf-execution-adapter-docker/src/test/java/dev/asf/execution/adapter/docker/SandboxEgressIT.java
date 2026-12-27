package dev.asf.execution.adapter.docker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.process.SandboxEgressContract;
import dev.asf.execution.core.domain.model.SandboxKey;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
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

    /**
     * The check for "no network" does not find this: an internal network has no route out, but the host can have an
     * address on it all the same. With rootless Podman "the host" is the network namespace of Podman.
     */
    @Test
    void theHostIsUnreachableByEveryAddressThatItHasOnTheNetworkOfTheSandbox() throws Exception {
        var id = create(List.of("registry.test"));
        var listener = listener();
        try (var lines = new BufferedReader(new InputStreamReader(listener.getInputStream(), StandardCharsets.UTF_8))) {
            var port = Integer.parseInt(lines.readLine());
            // The first address of the subnet, where the gateway of a network is.
            var gateway = host(repository, CLI, "network", "inspect", "--format", subnetFormat(), id.toString())
                    .strip()
                    .replaceAll("\\.0/\\d+$", ".1");
            var addresses = new ArrayList<>(List.of(gateway + ":" + port));
            var linkLocal = Pattern.compile("fe80::[0-9a-f:]+").matcher(bridgeAddresses(id.toString()));
            while (linkLocal.find()) {
                addresses.add("[" + linkLocal.group() + "%25eth0]:" + port);
            }

            for (var address : addresses) {
                var result = sh(id, "curl -sS -g -m 5 --noproxy '*' http://" + address + "/");
                assertNotEquals(0, result.exitCode(), "connected to " + address);
            }
        } finally {
            listener.descendants().forEach(ProcessHandle::destroy);
            listener.destroy();
        }
    }

    /** Listens on all addresses beside the bridges of the container tool, and says its port. */
    private static Process listener() throws Exception {
        var source = Files.createTempDirectory("asf-listener-").resolve("Listener.java");
        Files.writeString(source, """
                public class Listener {
                    public static void main(String[] args) throws Exception {
                        try (var server = new java.net.ServerSocket(0)) {
                            System.out.println(server.getLocalPort());
                            while (true) {
                                try (var client = server.accept()) {
                                    client.getInputStream().read(new byte[4096]);
                                    client.getOutputStream().write("HTTP/1.1 200 OK\\r\\nContent-Length: 0\\r\\n\\r\\n".getBytes());
                                }
                            }
                        }
                    }
                }
                """);
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        return new ProcessBuilder(besideTheBridges(java, source.toString()))
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
    }

    /** With rootless Podman the bridges are in a network namespace of their own. */
    private static List<String> besideTheBridges(String... command) throws Exception {
        var all = new ArrayList<String>();
        if (CLI.equals("podman")
                && host(repository, CLI, "info", "--format", "{{.Host.Security.Rootless}}").strip().equals("true")) {
            all.addAll(List.of("podman", "unshare", "--rootless-netns"));
        }
        all.addAll(List.of(command));
        return all;
    }

    private static String subnetFormat() {
        return CLI.equals("podman") ? "{{(index .Subnets 0).Subnet}}" : "{{(index .IPAM.Config 0).Subnet}}";
    }

    private static String bridgeAddresses(String network) throws Exception {
        var bridge = CLI.equals("podman")
                ? host(repository, CLI, "network", "inspect", "--format", "{{.NetworkInterface}}", network).strip()
                : "br-" + host(repository, CLI, "network", "inspect", "--format", "{{.Id}}", network).substring(0, 12);
        return host(repository, besideTheBridges("ip", "-6", "-o", "addr", "show", "dev", bridge).toArray(String[]::new));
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
