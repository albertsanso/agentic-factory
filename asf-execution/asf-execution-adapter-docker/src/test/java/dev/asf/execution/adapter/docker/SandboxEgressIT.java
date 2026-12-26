package dev.asf.execution.adapter.docker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.platform.kernel.RunId;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Sandboxes with an allow-list, on real containers of the tool that ASF_CONTAINER_CLI names. It builds the image of
 * the proxy from the jar of this build. A proxy never connects to a private address, so what is reachable
 * through it is a public host: those cases are skipped without internet access.
 */
class SandboxEgressIT {

    private static final String IMAGE = "docker.io/library/maven:3-eclipse-temurin-25";
    private static final String PROXY_IMAGE = "localhost/asf-test/egress-proxy:it";
    private static final String ORIGIN = "asf-test-origin";
    private static final List<SandboxKey> CREATED = new ArrayList<>();
    private static final String CLI = cli();

    @TempDir
    static Path repository;

    private static boolean internet;

    @BeforeAll
    static void prepare() throws Exception {
        Files.writeString(repository.resolve("kept.txt"), "one\n");
        host(repository, "git", "init", "-q");
        host(repository, "git", "add", ".");
        host(repository, "git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "first");
        buildProxyImage();
        internet = new ProcessBuilder("curl", "-sS", "-m", "10", "-o", "/dev/null", "https://example.com")
                        .start()
                        .waitFor()
                == 0;
    }

    @AfterAll
    static void cleanUp() throws Exception {
        var service = service(List.of(), Duration.ofMinutes(10));
        CREATED.forEach(service::destroy);
        new ProcessBuilder(CLI, "rm", "--force", ORIGIN).start().waitFor();
    }

    @Test
    void aSandboxWithoutAListHasNoNetworkAndNoProxy() {
        var id = create(List.of());

        assertEquals("", interfaces(id));
        assertEquals("", sh(id, "env | grep -i proxy").stdout().strip());
        assertNotEquals(0, sh(id, "curl -sS -m 5 https://example.com").exitCode());
        assertEquals(List.of(), service(List.of(), Duration.ofMinutes(10)).egress(id));
    }

    @Test
    void aSandboxWithAListReachesOnlyItsProxy() {
        assumeTrue(internet, "no internet access");
        var id = create(List.of("example.com"));

        // A way out exists, but only to the proxy, whose address the variables hold.
        assertTrue(interfaces(id).contains("eth0"), interfaces(id));
        assertTrue(sh(id, "echo $HTTPS_PROXY").stdout().startsWith("http://"));
        // Without the proxy there is no route and no name resolution.
        assertNotEquals(0, sh(id, "curl -sS -m 5 --noproxy '*' https://example.com").exitCode());
        assertNotEquals(0, sh(id, "getent hosts example.com").exitCode());

        var allowed = sh(id, "curl -sS -m 20 -o /dev/null https://example.com");
        assertEquals(0, allowed.exitCode(), allowed.stderr());
        assertEquals(1, allowed.egress().size());
        assertEquals("ALLOWED", allowed.egress().getFirst().decision());
        assertEquals("example.com", allowed.egress().getFirst().host());
        assertEquals(443, allowed.egress().getFirst().port());

        var refused = sh(id, "curl -sS -m 20 -o /dev/null https://example.org");
        assertNotEquals(0, refused.exitCode());
        assertEquals(1, refused.egress().size());
        assertEquals("REFUSED", refused.egress().getFirst().decision());
        assertEquals("NOT_LISTED", refused.egress().getFirst().reason());
        assertEquals("example.org", refused.egress().getFirst().host());
        assertTrue(refused.egress().getFirst().sequence() > allowed.egress().getFirst().sequence());
    }

    @Test
    void anUnlistedHostIsRefusedAndRecorded() {
        var id = create(List.of("registry.test"));

        var result = sh(id, "curl -sS -m 20 -o /dev/null https://other.test");

        assertNotEquals(0, result.exitCode());
        assertEquals(1, result.egress().size());
        assertEquals("REFUSED", result.egress().getFirst().decision());
        assertEquals("other.test", result.egress().getFirst().host());
    }

    @Test
    void anotherContainerOfTheFactoryIsUnreachableEvenWhenListed() throws Exception {
        var id = create(List.of(ORIGIN + ":8443"));
        // A container on the outbound network, which has a private address and is known there by name.
        host(repository, CLI, "rm", "--force", ORIGIN);
        host(repository, CLI, "run", "--detach", "--rm", "--name", ORIGIN, "--network", DockerRuntime.OUTBOUND_NETWORK, IMAGE, "sleep", "300");

        var result = sh(id, "curl -sS -m 20 -o /dev/null https://" + ORIGIN + ":8443");

        assertNotEquals(0, result.exitCode());
        assertEquals(1, result.egress().size(), result.egress().toString());
        assertEquals("REFUSED", result.egress().getFirst().decision());
        assertEquals("PRIVATE_ADDRESS", result.egress().getFirst().reason());
        // Nor can the sandbox reach it without the proxy.
        assertNotEquals(0, sh(id, "curl -sS -m 5 --noproxy '*' https://" + ORIGIN + ":8443").exitCode());
    }

    @Test
    void requestsOfABackgroundProcessAreReturnedOnceBySeparateDrains() throws Exception {
        var id = create(List.of("registry.test"));
        assertEquals(0, sh(id, "(sleep 3; curl -s -m 10 -o /dev/null https://late.test) >/dev/null 2>&1 & echo started").exitCode());
        var service = service(List.of(), Duration.ofMinutes(10));

        var first = new ArrayList<EgressRecord>();
        for (var i = 0; i < 30 && first.isEmpty(); i++) {
            Thread.sleep(500);
            first.addAll(service.egress(id));
        }

        assertEquals(1, first.size());
        assertEquals("late.test", first.getFirst().host());
        // Each record is returned once, by the next drain as by the next command.
        assertEquals(List.of(), service.egress(id));
        assertEquals(List.of(), sh(id, "true").egress());
        var next = sh(id, "curl -s -m 10 -o /dev/null https://again.test");
        assertEquals(1, next.egress().size());
        assertEquals(first.getFirst().sequence() + 1, next.egress().getFirst().sequence());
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

    @Test
    void destroyingASandboxRemovesItsProxyAndItsNetwork() throws Exception {
        var id = create(List.of("registry.test"));

        service(List.of(), Duration.ofMinutes(10)).destroy(id);
        service(List.of(), Duration.ofMinutes(10)).destroy(id);

        assertFalse(networks().contains(id.toString()));
        assertEquals("", host(repository, CLI, "ps", "--all", "--filter", "name=" + id, "--format", "{{.Names}}").strip());
    }

    private static List<String> networks() throws Exception {
        return host(repository, CLI, "network", "ls", "--format", "{{.Name}}").lines().toList();
    }

    private static SandboxKey create(List<String> egress) {
        var id = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        CREATED.add(id);
        service(egress, Duration.ofMinutes(10)).create(id, "demo", null);
        return id;
    }

    private static ProgramResult sh(SandboxKey id, String script) {
        return service(List.of(), Duration.ofMinutes(10))
                .run(id, new Program(List.of("sh", "-c", script), null, Duration.ofSeconds(60), 100_000));
    }

    private static SandboxService service(List<String> egress, Duration lifetime) {
        return new SandboxService(
                Map.of("demo", new Repository(repository.toString(), IMAGE, egress)),
                new GitSourceControl(),
                RUNTIME);
    }

    /** One runtime for all, as in the process: it holds the cursors. */
    private static final DockerRuntime RUNTIME =
            new DockerRuntime(CLI, new Limits("256m", "1", 100, "64m", Duration.ofMinutes(10)), PROXY_IMAGE, isolation());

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

    private static String host(Path directory, String... command) throws Exception {
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes());
        var code = process.waitFor();
        if (code != 0 && !(command.length > 2 && command[1].equals("rm"))) {
            throw new IOException(String.join(" ", command) + " failed: " + output);
        }
        return output;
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

    /** The network interfaces besides the loopback one, which gVisor does not list; it has no /sys/class/net. */
    private static String interfaces(SandboxKey id) {
        return sh(id, "tail -n +3 /proc/net/dev | cut -d: -f1 | tr -d ' ' | grep -vx lo; true").stdout().strip();
    }

    /** Isolated only when a runtime for that is named, as most machines have none. */
    private static DockerRuntime.Isolation isolation() {
        var runtime = System.getenv("ASF_SANDBOX_RUNTIME");
        return runtime == null || runtime.isBlank()
                ? DockerRuntime.Isolation.sharedKernel()
                : DockerRuntime.Isolation.ownKernel(runtime);
    }
}
