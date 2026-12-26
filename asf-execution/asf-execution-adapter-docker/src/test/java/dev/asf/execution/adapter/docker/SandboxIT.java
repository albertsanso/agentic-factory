package dev.asf.execution.adapter.docker;

import dev.asf.platform.kernel.Patch;
import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.Merge;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.Purpose;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.Scanner;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.platform.kernel.RunId;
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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Uses real containers, of the tool that ASF_CONTAINER_CLI names. Without it: Docker, or Podman if that is
 * what is installed.
 */
class SandboxIT {

    private static final String IMAGE = "docker.io/library/maven:3-eclipse-temurin-25";
    private static final List<SandboxKey> CREATED = new ArrayList<>();
    /** The network interfaces besides the loopback one, which gVisor does not list; it has no /sys/class/net. */
    private static final String INTERFACES = "tail -n +3 /proc/net/dev | cut -d: -f1 | tr -d ' ' | grep -vx lo; true";
    private static final String KERNEL = "cat /proc/sys/kernel/osrelease";
    private static SandboxService sandboxes;
    private static String head;

    @TempDir
    static Path repository;

    @BeforeAll
    static void createRepository() throws Exception {
        Files.writeString(repository.resolve("kept.txt"), "one\ntwo\n");
        Files.writeString(repository.resolve("removed.txt"), "bye\n");
        host("git", "init", "-q");
        host("git", "add", ".");
        host("git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "first");
        head = host("git", "rev-parse", "HEAD").strip();
        sandboxes = service(Duration.ofMinutes(10));
    }

    @AfterAll
    static void destroyAll() {
        // Null when the setup failed; its error is then the one to report.
        if (sandboxes != null) {
            CREATED.forEach(sandboxes::destroy);
        }
    }

    @Test
    void isolatesTheCode() {
        var id = create(null);

        assertEquals("1000", sh(id, "id -u").stdout().strip());
        assertNotEquals(0, sh(id, "touch /usr/x").exitCode());
        // Any user but root would fail to write there, so the mount itself is checked as well.
        assertTrue(sh(id, "awk '$2 == \"/\" {print $4}' /proc/mounts").stdout().startsWith("ro"));
        assertEquals("", sh(id, INTERFACES).stdout().strip());
        assertNotEquals(0, sh(id, "timeout 5 bash -c 'exec 3<>/dev/tcp/1.1.1.1/443'").exitCode());
        assertNotEquals(0, sh(id, "git ls-remote https://github.com/git/git").exitCode());
        assertEquals("0000000000000000", sh(id, "awk '/CapEff/ {print $2}' /proc/self/status").stdout().strip());
        // What a program could gain at most, which is also empty for every user.
        assertEquals("0000000000000000", sh(id, "awk '/CapBnd/ {print $2}' /proc/self/status").stdout().strip());
        assertEquals("1", sh(id, "awk '/NoNewPrivs/ {print $2}' /proc/self/status").stdout().strip());
        assertFalse(sh(id, "env").stdout().contains(System.getProperty("user.home")));
        assertFalse(sh(id, "cat .git/config").stdout().contains(repository.toString()));
    }

    @Test
    void aScanRunsTheImageOfTheScannersAndIgnoresTheEgressOfTheRepository() throws Exception {
        // The image of the repository does not exist, and its list would need a proxy that is not configured.
        var scanning = new SandboxService(
                Map.of("demo", new Repository(repository.toString(), "localhost/asf/none", List.of("registry.test"))),
                new GitSourceControl(),
                new DockerRuntime(cli(), new Limits("256m", "1", 100, "64m", Duration.ofMinutes(10)), isolation()),
                SandboxService.DEFAULT_MAX_CHANGE_BYTES,
                new Scanner(IMAGE, List.of()));
        var id = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        CREATED.add(id);

        scanning.create(id, "demo", null, Purpose.SCAN);

        assertEquals("", sh(scanning, id, INTERFACES).stdout().strip());
        if (isolation().ownsKernel()) {
            assertNotEquals(kernelOfTheHost(), sh(scanning, id, KERNEL).stdout().strip());
        }
    }

    @Test
    void readsFilesOfTheWorkspaceAndNothingElse() {
        var id = create(null);
        var checksum = sh(id, "head -c 3000000 /dev/urandom > big.bin; sha256sum < big.bin; ln -s /etc/passwd out")
                .stdout();

        var big = sandboxes.readFile(id, "big.bin").orElseThrow();

        assertEquals(3_000_000, big.length);
        assertTrue(checksum.startsWith(sha256(big)), checksum);
        assertTrue(sandboxes.readFile(id, "nothing.xml").isEmpty());
        for (var path : List.of("out", "../etc/passwd", "/etc/passwd")) {
            assertEquals(
                    Reason.REJECTED,
                    assertThrows(SandboxFailure.class, () -> sandboxes.readFile(id, path), path).reason());
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return java.util.HexFormat.of()
                    .formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void hasTheKernelOfTheRuntimeThatIsolates() throws Exception {
        assumeTrue(isolation().ownsKernel(), "no runtime that isolates is named (ASF_SANDBOX_RUNTIME)");

        var own = sh(create(null), KERNEL).stdout().strip();

        assertFalse(own.isEmpty());
        assertNotEquals(kernelOfTheHost(), own);
    }

    /** Whatever the runtime shows of its limits inside, what counts is that what is forbidden does not happen. */
    @Test
    void endsWhatUsesMoreMemoryThanItsLimit() {
        var bystander = create(null);
        var greedy = create(null);

        var output = attempt(greedy, "x=$(head -c 600000000 /dev/zero | tr '\\0' a); echo survived ${#x}");

        assertFalse(output.contains("survived"), output);
        assertEquals("ok\n", sh(bystander, "echo ok").stdout());
    }

    @Test
    void startsNoMoreProcessesThanItsLimit() {
        var bystander = create(null);
        var greedy = create(null);

        // Far above 100, and above what a runtime that isolates allows for them.
        var output = attempt(greedy, """
                i=0; while [ $i -lt 600 ]; do sleep 30 >/dev/null 2>&1 & i=$((i+1)); done; echo all-started""");

        assertFalse(output.contains("all-started"), output);
        assertEquals("ok\n", sh(bystander, "echo ok").stdout());
    }

    /** What a script printed; nothing if it took its sandbox with it, which a limit may. */
    private static String attempt(SandboxKey id, String script) {
        try {
            return sh(id, script).stdout();
        } catch (SandboxFailure e) {
            assertEquals(Reason.LOST, e.reason(), e.getMessage());
            return "";
        }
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
    private static void assertRefused(DockerRuntime runtime, String reason) throws Exception {
        var name = "asf-test-refused-" + UUID.randomUUID();

        var failure = assertThrows(SandboxFailure.class, () -> runtime.start(name, IMAGE, head, List.of()));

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

    private static String kernelOfTheHost() throws Exception {
        return info(cli().endsWith("docker") ? "{{.KernelVersion}}" : "{{.Host.Kernel}}");
    }

    @Test
    void handsChangesToTheNextSandbox() {
        var first = create(null);
        assertEquals(new Changes(head, Patch.of(new byte[0])), sandboxes.changes(first).orElseThrow());
        var script = """
                echo three >> kept.txt; rm removed.txt; mkdir -p 'a dir'; echo 'ünï' > 'a dir/new.txt'
                head -c 5000 /dev/urandom > data.bin; printf '#!/bin/sh\\necho hi' > run.sh; chmod +x run.sh
                sha256sum data.bin""";
        var checksum = sh(first, script).stdout();
        // Commits in the sandbox make no difference.
        sh(first, "git add -A; git -c user.name=a -c user.email=a@b commit -qm x");
        var changes = sandboxes.changes(first).orElseThrow();

        var second = create(changes);

        assertEquals(checksum, sh(second, "sha256sum data.bin").stdout());
        assertEquals("hi\n", sh(second, "./run.sh").stdout());
        assertEquals("ünï\n", sh(second, "cat 'a dir/new.txt'").stdout());
        assertEquals("one\ntwo\nthree\n", sh(second, "cat kept.txt; ls removed.txt 2>/dev/null").stdout());
        assertEquals(changes, sandboxes.changes(second).orElseThrow());
    }

    @Test
    void handsOnFilesOfAnyEncodingByteForByte() {
        var first = create(null);
        // "café" in ISO 8859-1, and a valid UTF-8 file that holds the replacement character.
        sh(first, "printf 'caf\\351\\n' > latin1.txt; printf 'a\\357\\277\\275b\\n' > replaced.txt");
        var checksums = sh(first, "sha256sum latin1.txt replaced.txt").stdout();

        var changes = sandboxes.changes(first).orElseThrow();
        var second = create(changes);

        assertEquals(checksums, sh(second, "sha256sum latin1.txt replaced.txt").stdout());
        assertEquals(changes, sandboxes.changes(second).orElseThrow());
    }

    @Test
    void appliesAChangeThatConflictsWithAThreeWayMergeAndLeavesMarkers(@TempDir Path moved) throws Exception {
        // "base" holds A.txt with three lines; the change edits line 2 against it; the head then edits it too.
        Files.writeString(moved.resolve("A.txt"), "1\n2\n3\n");
        Files.writeString(moved.resolve("B.txt"), "b\n");
        in(moved, "git", "init", "-q");
        in(moved, "git", "add", ".");
        in(moved, "git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "base");
        var base = in(moved, "git", "rev-parse", "HEAD").strip();
        // A real diff, because a three-way merge needs the blob IDs that it names.
        Files.writeString(moved.resolve("A.txt"), "1\nII\n3\n");
        Files.writeString(moved.resolve("B.txt"), "b\nc\n");
        var conflicting = Patch.of(in(moved, "git", "diff", "--no-color").getBytes());
        in(moved, "git", "checkout", "-q", ".");
        Files.writeString(moved.resolve("A.txt"), "1\ntwo\n3\n");
        in(moved, "git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-aqm", "head");
        var newBase = in(moved, "git", "rev-parse", "HEAD").strip();
        var service = new SandboxService(
                Map.of("demo", new Repository(moved.toString(), IMAGE)),
                new GitSourceControl(),
                new DockerRuntime(cli(), new Limits("256m", "1", 100, "64m", Duration.ofMinutes(10)), isolation()));
        var failed = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        var merged = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        CREATED.add(failed);
        CREATED.add(merged);

        // Without the merge, the change does not apply to the moved base.
        assertThrows(SandboxFailure.class, () -> service.create(failed, "demo", new Changes(newBase, conflicting)));
        service.create(merged, "demo", new Changes(newBase, conflicting, true));

        var file = sh(service, merged, "cat A.txt").stdout();
        assertTrue(file.contains("<<<<<<<") && file.contains("=======") && file.contains(">>>>>>>"), file);
        assertEquals("b\nc\n", sh(service, merged, "cat B.txt").stdout());
        assertFalse(sh(service, merged, "git ls-files --unmerged").stdout().isBlank());
        // The agent resolves it, and the diff is taken against the new base.
        sh(service, merged, "printf '1\\nresolved\\n3\\n' > A.txt");
        var changes = service.changes(merged).orElseThrow();
        assertEquals(newBase, changes.baseCommit());
        var patch = new String(changes.patch().bytes());
        assertTrue(patch.contains("+resolved"), patch);
        assertTrue(patch.contains("+c"), patch);
        assertFalse(patch.contains("<<<<<<<"), patch);
        assertNotEquals(base, newBase);
    }

    /** What a script makes of the repository, from the head or on top of a state. */
    private static Changes changed(Changes start, String script) {
        var id = create(start);
        var result = sh(id, script);
        assertEquals(0, result.exitCode(), result.stderr());
        return sandboxes.changes(id).orElseThrow();
    }

    private static SandboxKey merged(Changes ancestor, Changes ours, Changes theirs) {
        var id = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        CREATED.add(id);
        sandboxes.create(id, "demo", ours, Purpose.WORK, new Merge(ancestor.patch(), theirs.patch()));
        return id;
    }

    @Test
    void mergesChangesWithACommonPartByteForByte() {
        // The common part is in both sides, as every change is the whole difference from the base commit.
        var ancestor = changed(null, """
                seq 1 20 > lines.txt; printf 'a\\r\\nb\\r\\nc\\r\\nd\\r\\ne\\r\\n' > crlf.txt; echo common > common.txt""");
        var ours = changed(ancestor, "sed -i 's/^2$/two/' lines.txt; echo ours > ours.txt; sed -i 's/^a/A/' crlf.txt");
        var theirs = changed(ancestor, """
                sed -i 's/^19$/nineteen/' lines.txt; rm removed.txt; sed -i 's/^e/E/' crlf.txt
                head -c 5000 /dev/zero | tr '\\0' '\\351' > data.bin; printf '\\0\\377' >> data.bin""");

        var id = merged(ancestor, ours, theirs);

        assertEquals(List.of(), sandboxes.conflicts(id));
        assertEquals(head, sh(id, "git rev-parse HEAD").stdout().strip());
        assertFalse(sh(id, "git status").stdout().contains("cherry-pick"));
        var result = sandboxes.changes(id).orElseThrow();
        assertEquals(head, result.baseCommit());
        var next = create(result);
        assertEquals(result, sandboxes.changes(next).orElseThrow());
        assertEquals(
                "ok\n",
                sh(next, """
                        seq 1 20 | sed 's/^2$/two/; s/^19$/nineteen/' | cmp - lines.txt &&
                        printf 'A\\r\\nb\\r\\nc\\r\\nd\\r\\nE\\r\\n' | cmp - crlf.txt &&
                        { head -c 5000 /dev/zero | tr '\\0' '\\351'; printf '\\0\\377'; } | cmp - data.bin &&
                        [ ! -e removed.txt ] && [ -e ours.txt ] && [ -e common.txt ] && echo ok""").stdout());
    }

    @Test
    void mergesASideWithoutChanges() {
        var none = new Changes(head, Patch.of(new byte[0]));
        var ours = changed(null, "echo ours > ours.txt");

        assertEquals(ours, sandboxes.changes(merged(none, ours, none)).orElseThrow());
        assertEquals(ours, sandboxes.changes(merged(none, none, ours)).orElseThrow());
    }

    @Test
    void namesTheFilesInConflictAndLeavesThemToBeResolved() {
        var none = new Changes(head, Patch.of(new byte[0]));
        var ours = changed(null, "echo ours > kept.txt; echo changed > removed.txt; echo ours > 'n ü.txt'; echo x > x.txt");
        var theirs = changed(null, "echo theirs > kept.txt; rm removed.txt; echo theirs > 'n ü.txt'; echo y > y.txt");

        var id = merged(none, ours, theirs);

        assertEquals(List.of("kept.txt", "n ü.txt", "removed.txt"), sandboxes.conflicts(id));
        assertTrue(sh(id, "cat kept.txt").stdout().contains("<<<<<<<"));
        assertEquals("x\ny\n", sh(id, "cat x.txt y.txt").stdout());

        sh(id, "echo both > kept.txt; echo both > 'n ü.txt'; rm removed.txt");
        var next = create(sandboxes.changes(id).orElseThrow());
        assertEquals("both\nboth\nx\ny\n", sh(next, "cat kept.txt 'n ü.txt' x.txt y.txt").stdout());
        assertNotEquals(0, sh(next, "test -e removed.txt").exitCode());
    }

    @Test
    void refusesToMergeAPatchThatDoesNotFitTheBaseCommit() {
        var none = new Changes(head, Patch.of(new byte[0]));
        var other = new Changes(head, Patch.of("""
                diff --git a/kept.txt b/kept.txt
                --- a/kept.txt
                +++ b/kept.txt
                @@ -1,1 +1,1 @@
                -something else
                +new
                """.getBytes()));

        assertEquals(
                Reason.REJECTED, assertThrows(SandboxFailure.class, () -> merged(none, none, other)).reason());
    }

    @Test
    void appliesACleanChangeThatIsMarkedThreeWayAsBefore() {
        var id = create(new Changes(
                head, Patch.of("diff --git a/kept.txt b/kept.txt\n--- a/kept.txt\n+++ b/kept.txt\n@@ -1,2 +1,3 @@\n one\n two\n+three\n".getBytes()), true));

        assertEquals("one\ntwo\nthree\n", sh(id, "cat kept.txt").stdout());
        assertEquals("", sh(id, "git ls-files --unmerged").stdout());
    }

    @Test
    void keepsNonAsciiFileNames() {
        var id = create(null);
        // A lost "ü" or "ï" turns into "?", which the shell would match against this file.
        sh(id, "echo untouched > xnx.txt");

        sh(id, "echo new | tee ünï.txt");

        var read = sandboxes.run(id, new Program(List.of("cat", "ünï.txt"), null, Duration.ofSeconds(60), 1000));
        assertEquals("new\n", read.stdout());
        assertEquals("untouched\n", sh(id, "cat xnx.txt").stdout());
        assertEquals(
                "?? xnx.txt\n?? ünï.txt\n",
                sh(id, "git -c core.quotePath=false status --porcelain").stdout());
    }

    @Test
    void stopsACommandThatTakesTooLong() {
        var id = create(null);

        var result = sandboxes.run(id, new Program(List.of("sleep", "60"), null, Duration.ofSeconds(1), 1000));

        assertTrue(result.timedOut());
        assertEquals("ok\n", sh(id, "echo ok").stdout());
    }

    @Test
    void doesNotWaitForBackgroundProcesses() {
        var id = create(null);

        var start = System.nanoTime();
        assertEquals(0, sh(id, "sleep 25 & echo started").exitCode());

        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 15);
    }

    @Test
    void reportsALostSandboxAndAnUnknownRepository() {
        var id = create(null);
        sandboxes.destroy(id);

        assertEquals(Reason.LOST, assertThrows(SandboxFailure.class, () -> sh(id, "ls")).reason());
        assertTrue(sandboxes.changes(id).isEmpty());
        assertEquals(
                Reason.REJECTED, assertThrows(SandboxFailure.class, () -> sandboxes.create(id, "/etc", null)).reason());
    }

    @Test
    void endsByItselfAfterItsLifetime() throws Exception {
        var id = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        CREATED.add(id);
        service(Duration.ofSeconds(3)).create(id, "demo", null);

        for (int i = 0; i < 20 && sandboxes.changes(id).isPresent(); i++) {
            Thread.sleep(500);
        }

        assertTrue(sandboxes.changes(id).isEmpty());
    }

    private static SandboxKey create(Changes start) {
        var id = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        CREATED.add(id);
        sandboxes.create(id, "demo", start);
        return id;
    }

    private static ProgramResult sh(SandboxService service, SandboxKey id, String script) {
        return service.run(id, new Program(List.of("sh", "-c", script), null, Duration.ofSeconds(60), 100_000));
    }

    private static String in(Path directory, String... command) throws Exception {
        var process = new ProcessBuilder(command).directory(directory.toFile()).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor());
        return output;
    }

    private static ProgramResult sh(SandboxKey id, String script) {
        return sandboxes.run(id, new Program(List.of("sh", "-c", script), null, Duration.ofSeconds(60), 100_000));
    }

    private static SandboxService service(Duration lifetime) {
        return new SandboxService(
                Map.of("demo", new Repository(repository.toString(), IMAGE)),
                new GitSourceControl(),
                new DockerRuntime(cli(), new Limits("256m", "1", 100, "64m", lifetime), isolation()));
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
        var process = new ProcessBuilder(command).directory(repository.toFile()).start();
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
