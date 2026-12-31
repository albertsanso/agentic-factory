package dev.asf.execution.adapter.docker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxFailure.Reason;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A sandbox that removes itself in the middle of an operation, which real containers do too rarely to test. A script
 * stands in for the container tool: a command that it is told to lose the sandbox at fails as for a missing one.
 */
class DockerRuntimeTest {

    @TempDir
    Path directory;

    @Test
    void aSandboxThatEndsBeforeItIsInspectedDoesNotExist() throws IOException {
        assertTrue(losingAt("inspect").baseCommit("sandbox").isEmpty());
    }

    @Test
    void aSandboxThatEndsAfterACommandFailedIsLost() throws IOException {
        var runtime = losingAt("inspect");

        assertLost(() -> runtime.runRaw("sandbox", List.of("ls"), null, Duration.ofSeconds(5), 1000));
    }

    @Test
    void aSandboxThatEndsWhileItIsSetUpIsLost() throws IOException {
        var runtime = losingAt("exec");

        assertLost(() -> runtime.start("sandbox", "image", "base", List.of()));
    }

    @Test
    void aSandboxThatEndsWhileFilesAreCopiedIntoItIsLost() throws IOException {
        var runtime = losingAt("exec");

        assertLost(() -> runtime.upload("sandbox", directory));
    }

    @Test
    void aFailureOfASandboxThatIsStillThereIsNotALostOne() throws IOException {
        var runtime = losingAt("nothing");

        var failure = assertThrows(SandboxFailure.class, () -> runtime.baseCommit("sandbox"));

        assertEquals(Reason.UNAVAILABLE, failure.reason());
    }

    private static void assertLost(Runnable operation) {
        assertEquals(Reason.LOST, assertThrows(SandboxFailure.class, operation::run).reason());
    }

    /** {@code inspect} and {@code exec} always fail; the one named also removes the sandbox. */
    private DockerRuntime losingAt(String command) throws IOException {
        var cli = Files.writeString(directory.resolve("container-tool"), """
                #!/bin/sh
                gone='%s'
                [ "$1" = '%s' ] && touch "$gone"
                case "$1" in
                    ps) [ -e "$gone" ] || echo sandbox ;;
                    inspect | exec) echo 'Error: no such container' >&2; exit 125 ;;
                esac
                """.formatted(directory.resolve("gone"), command));
        Files.setPosixFilePermissions(cli, PosixFilePermissions.fromString("rwx------"));
        return new DockerRuntime(
                cli.toString(),
                new DockerRuntime.Limits("1g", "1", 100, "1g", Duration.ofMinutes(1)),
                DockerRuntime.Isolation.sharedKernel());
    }
}
