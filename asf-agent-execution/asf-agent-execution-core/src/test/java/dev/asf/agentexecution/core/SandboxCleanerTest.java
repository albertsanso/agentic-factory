package dev.asf.agentexecution.core;

import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.RunId;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SandboxCleanerTest {

    private final SandboxId sandbox = new SandboxId(new RunId(new UUID(0, 1)), 2);
    private final FakeRemovals removals = new FakeRemovals();
    private final FakeRemovals.Sandboxes sandboxes = new FakeRemovals.Sandboxes();
    private final SandboxCleaner cleaner = new SandboxCleaner(sandboxes, removals);

    @Test
    void notesASuccessfulRemoval() {
        assertTrue(cleaner.destroy(sandbox));

        assertEquals(java.util.List.of(sandbox), sandboxes.destroyed);
        assertEquals(java.util.List.of(sandbox.runId() + "/2"), removals.noted);
    }

    @Test
    void aFailureNotesNothingAndDoesNotReachTheCaller() {
        sandboxes.failing = Set.of(sandbox);

        assertFalse(cleaner.destroy(sandbox));

        assertEquals(java.util.List.of(), removals.noted);
    }
}
