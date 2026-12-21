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
    void storesTheRequestsThatTheProxyStillHoldsBeforeItRemovesTheSandbox() {
        var requests = new FakeEgressRequests();
        sandboxes.egress = java.util.List.of(
                new dev.asf.execution.api.EgressRequest(3, java.time.Instant.EPOCH, "other.test", 443, "REFUSED", "NOT_LISTED"));

        assertTrue(new SandboxCleaner(sandboxes, removals, requests).destroy(sandbox));

        assertEquals(1, requests.stored.size());
        assertEquals(3, requests.stored.getFirst().sequence());
        assertEquals(null, requests.stored.getFirst().toolCallId());
        assertEquals(sandbox.runId(), requests.stored.getFirst().runId());
        assertEquals(2, requests.stored.getFirst().attempt());
    }

    @Test
    void aFailedReadOfTheRequestsDoesNotStopTheRemoval() {
        sandboxes.egressFails = true;

        assertTrue(new SandboxCleaner(sandboxes, removals, new FakeEgressRequests()).destroy(sandbox));

        assertEquals(java.util.List.of(sandbox), sandboxes.destroyed);
    }

    @Test
    void aFailureNotesNothingAndDoesNotReachTheCaller() {
        sandboxes.failing = Set.of(sandbox);

        assertFalse(cleaner.destroy(sandbox));

        assertEquals(java.util.List.of(), removals.noted);
    }
}
