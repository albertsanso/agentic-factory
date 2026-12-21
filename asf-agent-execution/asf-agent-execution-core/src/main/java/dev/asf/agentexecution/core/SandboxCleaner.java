package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.EgressRequest;
import dev.asf.agentexecution.core.domain.port.EgressRequestRepository;
import dev.asf.agentexecution.core.domain.port.SandboxRemovalRepository;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Destroys sandboxes that no claim needs any more. A failure does no harm and reaches no caller: the removal
 * stays recorded, and the sweep tries it again.
 */
public class SandboxCleaner {

    private static final Logger log = LoggerFactory.getLogger(SandboxCleaner.class);

    private final SandboxApi sandboxes;
    private final SandboxRemovalRepository removals;
    private final EgressRequestRepository egressRequests;

    public SandboxCleaner(SandboxApi sandboxes) {
        this(sandboxes, SandboxRemovalRepository.NONE);
    }

    public SandboxCleaner(SandboxApi sandboxes, SandboxRemovalRepository removals) {
        this(sandboxes, removals, EgressRequestRepository.NONE);
    }

    public SandboxCleaner(
            SandboxApi sandboxes, SandboxRemovalRepository removals, EgressRequestRepository egressRequests) {
        this.sandboxes = sandboxes;
        this.removals = removals;
        this.egressRequests = egressRequests;
    }

    /**
     * Stores the requests that the proxy of the sandbox still holds, as requests of no tool call. A sandbox that
     * cannot be read is not waited for: the proxy goes with it, and the requests with it.
     */
    public void drainEgress(SandboxId sandbox) {
        try {
            var requests = sandboxes.egress(sandbox).stream()
                    .map(r -> new EgressRequest(
                            sandbox.runId(), sandbox.attempt(), r.sequence(), null, r.time(), r.host(), r.port(),
                            r.decision(), r.reason()))
                    .toList();
            if (!requests.isEmpty()) {
                egressRequests.insert(requests);
            }
        } catch (RuntimeException e) {
            log.warn("The egress requests of sandbox {} were not stored: {}", sandbox, e.getMessage());
        }
    }

    /** Whether the sandbox was removed. */
    public boolean destroy(SandboxId sandbox) {
        drainEgress(sandbox);
        return destroyDrained(sandbox);
    }

    /** As {@link #destroy}, for a caller that drained the sandbox just now. */
    public boolean destroyDrained(SandboxId sandbox) {
        try {
            sandboxes.destroy(sandbox);
        } catch (SandboxException e) {
            log.warn("Sandbox {} was not removed and is tried again: {}", sandbox, e.getMessage());
            return false;
        }
        removals.removed(sandbox.runId(), sandbox.attempt());
        return true;
    }
}
