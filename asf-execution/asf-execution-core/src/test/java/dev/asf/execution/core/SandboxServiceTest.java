package dev.asf.execution.core;

import dev.asf.platform.kernel.Patch;
import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.Purpose;
import dev.asf.execution.core.domain.model.Scanner;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.RawResult;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.platform.kernel.RunId;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SandboxServiceTest {

    private static final SandboxKey ID = new SandboxKey(new RunId(UUID.randomUUID()), 1);

    @Test
    void hasNoChangesWhenTheSandboxEndsBeforeACommand() {
        var containers = new Containers();
        containers.onRun = () -> {
            containers.exists = false;
            throw new SandboxFailure(Reason.LOST, "The sandbox no longer exists");
        };

        assertEquals(Optional.empty(), service(containers).changes(ID));
    }

    @Test
    void hasNoChangesWhenTheSandboxEndsDuringACommand() {
        var containers = new Containers();
        containers.onRun = () -> {
            containers.exists = false;
            return new ProgramResult(137, "", "", false, true);
        };

        assertEquals(Optional.empty(), service(containers).changes(ID));
    }

    @Test
    void reportsAFailureWhileTheSandboxExists() {
        var failure = new SandboxFailure(Reason.UNAVAILABLE, "did not answer in time");
        var containers = new Containers();
        containers.onRun = () -> {
            throw failure;
        };

        assertSame(failure, assertThrows(SandboxFailure.class, () -> service(containers).changes(ID)));
    }

    @Test
    void namesTheRepositoriesSortedAndWithoutTheirUrls() {
        var repository = new Repository("https://token@example.org/x.git", "image");
        var service = new SandboxService(Map.of("web", repository, "api", repository), null, new Containers());

        assertEquals(List.of("api", "web"), service.repositoryNames());
    }

    @Test
    void appliesAChangeWithAThreeWayMergeWhenAsked() {
        var containers = new Containers();
        var commands = new java.util.ArrayList<List<String>>();
        containers.canStart = true;
        containers.onRun = () -> new ProgramResult(0, "", "", false, false);
        containers.recorder = program -> commands.add(program.arguments());

        sandboxes(containers).create(ID, "demo", new Changes("abc", Patch.of("diff".getBytes()), true));

        var apply = commands.stream().filter(c -> c.contains("apply")).findFirst().orElseThrow();
        assertEquals(List.of("apply", "--index", "--whitespace=nowarn", "--3way", "-"), apply.subList(3, apply.size()));
    }

    @Test
    void appliesAChangeWithoutAThreeWayMergeByDefault() {
        var containers = new Containers();
        var commands = new java.util.ArrayList<List<String>>();
        containers.canStart = true;
        containers.onRun = () -> new ProgramResult(0, "", "", false, false);
        containers.recorder = program -> commands.add(program.arguments());

        sandboxes(containers).create(ID, "demo", new Changes("abc", Patch.of("diff".getBytes())));

        var apply = commands.stream().filter(c -> c.contains("apply")).findFirst().orElseThrow();
        assertEquals(List.of("apply", "--index", "--whitespace=nowarn", "-"), apply.subList(3, apply.size()));
    }

    @Test
    void conflictsOfAThreeWayMergeStayInTheFiles() {
        var containers = new Containers();
        containers.canStart = true;
        containers.script = program -> {
            if (program.arguments().contains("apply")) {
                return new ProgramResult(1, "", "Applied patch with conflicts", false, false);
            }
            if (program.arguments().contains("--unmerged")) {
                return new ProgramResult(0, "100644 abc 1\tA.java\n", "", false, false);
            }
            return new ProgramResult(0, "", "", false, false);
        };

        // No exception: the conflict is left for the agent to resolve.
        sandboxes(containers).create(ID, "demo", new Changes("abc", Patch.of("diff".getBytes()), true));
    }

    @Test
    void aFailedApplyWithoutConflictsStillFails() {
        var containers = new Containers();
        containers.canStart = true;
        containers.script = program -> program.arguments().contains("apply")
                ? new ProgramResult(1, "", "error: patch failed", false, false)
                : new ProgramResult(0, "", "", false, false);

        assertThrows(SandboxFailure.class, () -> sandboxes(containers).create(ID, "demo", new Changes("abc", Patch.of("diff".getBytes()), true)));
    }

    @Test
    void startsTheSandboxWithTheAllowListOfItsRepository() {
        var containers = new Containers();
        containers.canStart = true;
        containers.onRun = () -> new ProgramResult(0, "", "", false, false);
        var service = new SandboxService(
                Map.of("demo", new Repository("file:///demo", "image", List.of("registry.test", "pypi.test:443"))),
                (url, commit, directory) -> "abc",
                containers);

        service.create(ID, "demo", null);

        assertEquals(List.of("registry.test", "pypi.test:443"), containers.started);
    }

    @Test
    void aScanUsesTheImageOfTheScannersAndNotTheEgressOfTheRepository() {
        var containers = new Containers();
        containers.canStart = true;
        containers.onRun = () -> new ProgramResult(0, "", "", false, false);
        var repository = new Repository("file:///demo", "maven", List.of("repo.maven.apache.org"));
        var service = new SandboxService(
                Map.of("demo", repository),
                (url, commit, directory) -> "abc",
                containers,
                1024,
                new Scanner("asf/scanner", List.of()));

        service.create(ID, "demo", null, Purpose.SCAN);

        assertEquals("asf/scanner", containers.image);
        assertEquals(List.of(), containers.started);

        service.create(ID, "demo", null);

        assertEquals("maven", containers.image);
    }

    @Test
    void aScanWithoutAnImageOfTheScannersIsRejectedAndNamesTheSetting() {
        var service = sandboxes(new Containers());

        var failure = assertThrows(SandboxFailure.class, () -> service.create(ID, "demo", null, Purpose.SCAN));

        assertEquals(Reason.REJECTED, failure.reason());
        assertTrue(failure.getMessage().contains("ASF_SANDBOX_SCANNER_IMAGE"), failure.getMessage());

        assertEquals(Reason.REJECTED, failure.reason());
        assertTrue(failure.getMessage().contains("ASF_SANDBOX_SCANNER_IMAGE"), failure.getMessage());
    }

    @Test
    void startsTheSandboxWithoutNetworkWhenTheRepositoryHasNoList() {
        var containers = new Containers();
        containers.canStart = true;
        containers.onRun = () -> new ProgramResult(0, "", "", false, false);

        sandboxes(containers).create(ID, "demo", null);

        assertEquals(List.of(), containers.started);
    }

    @Test
    void returnsTheRequestsThatLeftTheSandboxWithTheResultOfACommand() {
        var request = new EgressRecord(1, java.time.Instant.EPOCH, "registry.test", 443, "ALLOWED", "LISTED");
        var containers = new Containers();
        containers.onRun = () -> new ProgramResult(0, "out", "", false, false);
        containers.pending = List.of(request);

        var result = service(containers).run(ID, new Program(List.of("true"), null, java.time.Duration.ofSeconds(1), 10));

        assertEquals(List.of(request), result.egress());
        assertEquals(List.of(), service(containers).egress(ID));
    }

    @Test
    void aFailedReadOfTheRequestsDoesNotFailTheCommand() {
        var containers = new Containers();
        containers.onRun = () -> new ProgramResult(0, "out", "", false, false);
        containers.egressFailure = new SandboxFailure(Reason.UNAVAILABLE, "no answer");

        var result = service(containers).run(ID, new Program(List.of("true"), null, java.time.Duration.ofSeconds(1), 10));

        assertEquals("out", result.stdout());
        assertEquals(List.of(), result.egress());
    }

    @Test
    void keepsTheBytesOfAPatchOnTheWayInAndOut() {
        var containers = new Containers();
        containers.canStart = true;
        containers.onRun = () -> new ProgramResult(0, "", "", false, false);
        var patch = new byte[] {'+', (byte) 0xE9, (byte) 0x85, 0, '\n'};
        containers.diff = patch;

        sandboxes(containers).create(ID, "demo", new Changes("abc", Patch.of(patch)));

        assertArrayEquals(patch, containers.input);
        assertEquals(Patch.of(patch), sandboxes(containers).changes(ID).orElseThrow().patch());
    }

    @Test
    void readsAFileUpToTheLimitAndSaysWhenThereIsNone() {
        var containers = new Containers();
        var service = new SandboxService(Map.of(), null, containers, 1024 * 1024);
        containers.onRun = () -> new ProgramResult(0, "x".repeat(1024 * 1024), "", false, false);
        assertEquals(1024 * 1024, service.readFile(ID, "target/report.xml").orElseThrow().length);

        containers.onRun = () -> new ProgramResult(0, "x".repeat(1024 * 1024 + 1), "", false, false);
        var tooLarge = assertThrows(SandboxFailure.class, () -> service.readFile(ID, "report.xml"));
        assertEquals("The file is larger than 1 MB", tooLarge.getMessage());

        containers.onRun = () -> new ProgramResult(3, "", "", false, false);
        assertTrue(service.readFile(ID, "missing.xml").isEmpty());
    }

    @Test
    void refusesAPathThatLeavesTheWorkspace() {
        var containers = new Containers();
        var service = service(containers);
        for (var path : java.util.List.of("/etc/passwd", "../secret", "a/../../b", "", " ")) {
            var failure = assertThrows(SandboxFailure.class, () -> service.readFile(ID, path), path);
            assertEquals(Reason.REJECTED, failure.reason());
        }
        // A link inside the workspace that leads out of it, which the sandbox reports.
        containers.onRun = () -> new ProgramResult(4, "", "", false, false);
        assertThrows(SandboxFailure.class, () -> service.readFile(ID, "link"));
    }

    @Test
    void takesAChangeAtTheLimitAndRefusesOneByteMore() {
        var containers = new Containers();
        containers.onRun = () -> new ProgramResult(0, "", "", false, false);
        var service = new SandboxService(Map.of(), null, containers, 1024 * 1024);
        containers.diff = new byte[1024 * 1024];

        assertEquals(1024 * 1024, service.changes(ID).orElseThrow().patch().size());

        containers.diff = new byte[1024 * 1024 + 1];
        var failure = assertThrows(SandboxFailure.class, () -> service.changes(ID));
        assertEquals(Reason.REJECTED, failure.reason());
        assertEquals("The changes are larger than 1 MB", failure.getMessage());
    }

    private static SandboxService sandboxes(ContainerRuntime containers) {
        return new SandboxService(
                Map.of("demo", new Repository("file:///demo", "image")),
                (url, commit, directory) -> "abc",
                containers);
    }

    private static SandboxService service(ContainerRuntime containers) {
        return new SandboxService(Map.of(), null, containers);
    }

    private static final class Containers implements ContainerRuntime {

        boolean exists = true;
        boolean canStart;
        List<String> started;
        String image;
        /** What the last command got on its input, and what "git diff" writes. */
        byte[] input;
        byte[] diff;
        List<EgressRecord> pending = List.of();
        SandboxFailure egressFailure;
        Supplier<ProgramResult> onRun;
        java.util.function.Consumer<Program> recorder;
        java.util.function.Function<Program, ProgramResult> script;

        @Override
        public Optional<String> baseCommit(String name) {
            return exists ? Optional.of("abc") : Optional.empty();
        }

        @Override
        public ProgramResult run(String name, Program command) {
            if (recorder != null) {
                recorder.accept(command);
            }
            return script != null ? script.apply(command) : onRun.get();
        }

        /** A patch goes in and comes out as bytes; the script answers as for any other command. */
        @Override
        public RawResult runRaw(
                String name, List<String> command, byte[] stdin, java.time.Duration timeout, int maxOutputBytes) {
            var result = run(name, new Program(command, null, timeout, maxOutputBytes));
            if (stdin != null) {
                input = stdin;
            }
            var output = diff != null && command.contains("diff") ? diff : result.stdout().getBytes();
            return new RawResult(
                    result.exitCode(),
                    java.util.Arrays.copyOf(output, Math.min(output.length, maxOutputBytes)),
                    result.stderr(),
                    output.length > maxOutputBytes);
        }

        @Override
        public void start(String name, String image, String baseCommit, List<String> egress) {
            if (!canStart) {
                throw new UnsupportedOperationException();
            }
            started = egress;
            this.image = image;
        }

        @Override
        public List<EgressRecord> egress(String name) {
            if (egressFailure != null) {
                throw egressFailure;
            }
            var records = pending;
            pending = List.of();
            return records;
        }

        @Override
        public void upload(String name, Path directory) {
            if (!canStart) {
                throw new UnsupportedOperationException();
            }
        }

        @Override
        public void remove(String name) {
            if (!canStart) {
                throw new UnsupportedOperationException();
            }
        }
    }
}
