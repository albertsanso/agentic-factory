package dev.asf.quality.core;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.quality.core.domain.port.SandboxRemovals;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Removes the sandboxes of checks. A removal that fails, because execution is down, is noted and tried again, as for
 * the sandboxes of runs; what a crash leaves is removed with the next attempt, or ends with the lifetime of the sandbox.
 */
public class SandboxCleanup {

    private static final Logger log = LoggerFactory.getLogger(SandboxCleanup.class);

    private final SandboxApi sandboxes;
    private final SandboxRemovals removals;

    public SandboxCleanup(SandboxApi sandboxes, SandboxRemovals removals) {
        this.sandboxes = sandboxes;
        this.removals = removals;
    }

    /** Never throws. */
    public void destroy(SandboxId id) {
        try {
            sandboxes.destroy(id);
        } catch (RuntimeException e) {
            log.warn("The sandbox {} of a check could not be removed; it is tried again: {}", id, e.getMessage());
            try {
                removals.record(id);
            } catch (RuntimeException noted) {
                log.warn("The removal of the sandbox {} could not be noted: {}", id, noted.getMessage());
            }
        }
    }

    /** Tries the removals that are due; one that fails stays. */
    public void removeDue() {
        for (var id : removals.takeDue()) {
            try {
                sandboxes.destroy(id);
                removals.removed(id);
            } catch (SandboxException e) {
                log.warn("The sandbox {} of a check could still not be removed: {}", id, e.getMessage());
            }
        }
    }
}
