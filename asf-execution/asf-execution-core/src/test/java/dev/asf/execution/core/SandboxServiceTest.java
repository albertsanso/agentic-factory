package dev.asf.execution.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.RunId;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class SandboxServiceTest {

    private static final SandboxId ID = new SandboxId(new RunId(UUID.randomUUID()), 1);

    @Test
    void hasNoChangesWhenTheSandboxEndsBeforeACommand() {
        var containers = new Containers();
        containers.onRun = () -> {
            containers.exists = false;
            throw new SandboxException(Reason.LOST, "The sandbox no longer exists");
        };

        assertEquals(Optional.empty(), service(containers).changes(ID));
    }

    @Test
    void hasNoChangesWhenTheSandboxEndsDuringACommand() {
        var containers = new Containers();
        containers.onRun = () -> {
            containers.exists = false;
            return new CommandResult(137, "", "", false, true);
        };

        assertEquals(Optional.empty(), service(containers).changes(ID));
    }

    @Test
    void reportsAFailureWhileTheSandboxExists() {
        var failure = new SandboxException(Reason.UNAVAILABLE, "did not answer in time");
        var containers = new Containers();
        containers.onRun = () -> {
            throw failure;
        };

        assertSame(failure, assertThrows(SandboxException.class, () -> service(containers).changes(ID)));
    }

    private static SandboxService service(ContainerRuntime containers) {
        return new SandboxService(Map.of(), null, containers);
    }

    private static final class Containers implements ContainerRuntime {

        boolean exists = true;
        Supplier<CommandResult> onRun;

        @Override
        public Optional<String> baseCommit(String name) {
            return exists ? Optional.of("abc") : Optional.empty();
        }

        @Override
        public CommandResult run(String name, Command command) {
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
