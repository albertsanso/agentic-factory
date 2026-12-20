package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StallRecorderTest {

    private static final Duration LIMIT = Duration.ofSeconds(5);

    @TempDir
    Path directory;

    @Test
    void recordsProgramsAndVirtualThreadsWhenWorkIsHeldUp() throws Exception {
        var file = directory.resolve("stall-test.log");
        var waiting = Thread.ofVirtual().name("a-virtual-thread-that-waits").start(() -> {
            try {
                Thread.sleep(Duration.ofMinutes(1));
            } catch (InterruptedException _) {
                // The test is over.
            }
        });
        try (var _ = new StallRecorder(file, "echo", self(), Duration.ZERO, LIMIT)) {
            Thread.sleep(200);
        } finally {
            waiting.interrupt();
        }

        assertThat(file).content().contains("== ", "ps --all --no-trunc", "events --since", "exit code 0");
        assertThat(directory.resolve("stall-test-this-threads.log")).content().contains("a-virtual-thread-that-waits");
    }

    /** A container tool that hangs is what the recorder may be there to show. */
    @Test
    void goesOnWhenAProgramDoesNotAnswer() throws Exception {
        var file = directory.resolve("stall-test.log");
        var hangs = Files.writeString(directory.resolve("hangs"), "#!/bin/sh\nexec sleep 60\n");
        Files.setPosixFilePermissions(hangs, PosixFilePermissions.fromString("rwx------"));

        try (var _ = new StallRecorder(file, hangs.toString(), Map.of(), Duration.ZERO, Duration.ofSeconds(1))) {
            Thread.sleep(200);
        }

        assertThat(file).content().containsSubsequence("hangs ps", "NO ANSWER", "hangs events", "NO ANSWER", "journalctl");
    }

    @Test
    void recordsNothingAndDoesNotWaitWhenWorkIsDoneInTime() throws Exception {
        var file = directory.resolve("stall-test.log");
        var started = System.nanoTime();

        try (var _ = new StallRecorder(file, "echo", self(), Duration.ofMinutes(1), LIMIT)) {
            // Done at once.
        }

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
        assertThat(directory).isEmptyDirectory();
    }

    private static Map<String, Long> self() {
        return Map.of("this", ProcessHandle.current().pid());
    }
}
