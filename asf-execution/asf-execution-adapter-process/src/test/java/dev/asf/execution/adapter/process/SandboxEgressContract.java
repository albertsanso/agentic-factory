package dev.asf.execution.adapter.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.platform.kernel.RunId;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

/**
 * Sandboxes with an allow-list, on every platform. A proxy never connects to a private address, so what is reachable
 * through it is a public host: those cases are skipped without internet access.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class SandboxEgressContract {

    private final List<SandboxKey> created = new ArrayList<>();

    @TempDir
    protected static Path repository;

    private boolean internet;

    /** One runtime for all, as in the process: it holds the cursors. */
    protected abstract ContainerRuntime runtime();

    protected abstract String image();

    /** A server of the factory's own network, as {@code host:port}, that the proxy can resolve to a private address. */
    protected abstract String anotherServer() throws Exception;

    /** Fails if anything of the sandbox or its proxy is still there. */
    protected abstract void assertNothingLeftOf(SandboxKey id) throws Exception;

    /** Before the first test: builds what the platform needs. */
    protected void prepare() throws Exception {}

    @BeforeAll
    void createRepository() throws Exception {
        Files.writeString(repository.resolve("kept.txt"), "one\n");
        host(repository, "git", "init", "-q");
        host(repository, "git", "add", ".");
        host(repository, "git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "first");
        prepare();
        internet = new ProcessBuilder("curl", "-sS", "-m", "10", "-o", "/dev/null", "https://example.com")
                        .start()
                        .waitFor()
                == 0;
    }

    @AfterAll
    void destroyAll() {
        var service = service(List.of());
        created.forEach(service::destroy);
    }

    @Test
    void aSandboxWithoutAListHasNoNetworkAndNoProxy() {
        var id = create(List.of());

        SandboxContract.assertNoNetwork(sh(id, SandboxContract.CONNECTIONS).stdout());
        assertEquals("", sh(id, "env | grep -i proxy").stdout().strip());
        assertNotEquals(0, sh(id, "curl -sS -m 5 https://example.com").exitCode());
        assertEquals(List.of(), service(List.of()).egress(id));
    }

    @Test
    void aSandboxWithAListReachesOnlyItsProxy() {
        assumeTrue(internet, "no internet access");
        var id = create(List.of("example.com"));

        // A way out exists, but only to the proxy, whose address the variables hold.
        assertTrue(sh(id, "echo $HTTPS_PROXY").stdout().startsWith("http://"));
        var connected = sh(id, "a=${HTTPS_PROXY#http://}; timeout 5 bash -c \"exec 3<>/dev/tcp/${a%:*}/${a#*:}\"");
        assertEquals(0, connected.exitCode(), connected.stderr());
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
    void requestsToItsOwnServerDoNotGoToTheProxy() {
        var id = create(List.of("registry.test"));

        var result = sh(id, """
                java -m jdk.httpserver -b 127.0.0.1 -p 8099 -d /workspace/repo > /dev/null 2>&1 &
                for host in localhost 127.0.0.1; do
                    curl -sS -m 20 --retry 20 --retry-delay 1 --retry-connrefused "http://$host:8099/kept.txt" || exit 1
                done""");

        assertEquals("one\none\n", result.stdout(), result.stderr());
        assertEquals(List.of(), result.egress());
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
        var origin = anotherServer();
        var id = create(List.of(origin));

        var result = sh(id, "curl -sS -m 20 -o /dev/null https://" + origin);

        assertNotEquals(0, result.exitCode());
        assertEquals(1, result.egress().size(), result.egress().toString());
        assertEquals("REFUSED", result.egress().getFirst().decision());
        assertEquals("PRIVATE_ADDRESS", result.egress().getFirst().reason());
        // Nor can the sandbox reach it without the proxy.
        assertNotEquals(0, sh(id, "curl -sS -m 5 --noproxy '*' https://" + origin).exitCode());
    }

    @Test
    void requestsOfABackgroundProcessAreReturnedOnceBySeparateDrains() throws Exception {
        var id = create(List.of("registry.test"));
        assertEquals(0, sh(id, "(sleep 3; curl -s -m 10 -o /dev/null https://late.test) >/dev/null 2>&1 & echo started").exitCode());
        var service = service(List.of());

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
    void destroyingASandboxRemovesItsProxyAndItsRules() throws Exception {
        var id = create(List.of("registry.test"));

        service(List.of()).destroy(id);
        service(List.of()).destroy(id);

        assertNothingLeftOf(id);
    }

    protected SandboxKey create(List<String> egress) {
        var id = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        created.add(id);
        service(egress).create(id, "demo", null);
        return id;
    }

    protected ProgramResult sh(SandboxKey id, String script) {
        return service(List.of())
                .run(id, new Program(List.of("sh", "-c", script), null, Duration.ofSeconds(60), 100_000));
    }

    private SandboxService service(List<String> egress) {
        return new SandboxService(
                Map.of("demo", new Repository(repository.toString(), image(), egress)),
                new GitSourceControl(),
                runtime());
    }

    protected static String host(Path directory, String... command) throws Exception {
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes());
        var code = process.waitFor();
        if (code != 0 && !(command.length > 2 && command[1].equals("rm"))) {
            throw new java.io.IOException(String.join(" ", command) + " failed: " + output);
        }
        return output;
    }
}
