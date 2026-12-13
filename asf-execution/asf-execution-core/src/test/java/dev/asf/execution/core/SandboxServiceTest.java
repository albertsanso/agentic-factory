package dev.asf.execution.core;

import dev.asf.execution.core.SandboxFailure.Reason;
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

    private static SandboxService service(ContainerRuntime containers) {
        return new SandboxService(Map.of(), null, containers);
    }

    private static final class Containers implements ContainerRuntime {

        boolean exists = true;
        Supplier<ProgramResult> onRun;

        @Override
        public Optional<String> baseCommit(String name) {
            return exists ? Optional.of("abc") : Optional.empty();
        }

        @Override
        public ProgramResult run(String name, Program command) {
            return onRun.get();
        }

        @Override
        public void start(String name, String image, String baseCommit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void upload(String name, Path directory) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void remove(String name) {
            throw new UnsupportedOperationException();
        }
    }
}
