package dev.asf.agentexecution.core;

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

    public SandboxCleaner(SandboxApi sandboxes) {
        this(sandboxes, SandboxRemovalRepository.NONE);
    }

    public SandboxCleaner(SandboxApi sandboxes, SandboxRemovalRepository removals) {
        this.sandboxes = sandboxes;
        this.removals = removals;
    }

    /** Whether the sandbox was removed. */
    public boolean destroy(SandboxId sandbox) {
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
