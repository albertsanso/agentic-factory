package dev.asf.execution.core;

import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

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

        sandboxes(containers).create(ID, "demo", new Changes("abc", "diff", true));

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

        sandboxes(containers).create(ID, "demo", new Changes("abc", "diff"));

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
        sandboxes(containers).create(ID, "demo", new Changes("abc", "diff", true));
    }

    @Test
    void aFailedApplyWithoutConflictsStillFails() {
        var containers = new Containers();
        containers.canStart = true;
        containers.script = program -> program.arguments().contains("apply")
                ? new ProgramResult(1, "", "error: patch failed", false, false)
                : new ProgramResult(0, "", "", false, false);

        assertThrows(SandboxFailure.class, () -> sandboxes(containers).create(ID, "demo", new Changes("abc", "diff", true)));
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

        @Override
        public void start(String name, String image, String baseCommit, List<String> egress) {
            if (!canStart) {
                throw new UnsupportedOperationException();
            }
            started = egress;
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
