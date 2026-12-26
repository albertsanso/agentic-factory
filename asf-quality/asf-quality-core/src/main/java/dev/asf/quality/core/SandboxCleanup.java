package dev.asf.quality.core;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.quality.core.domain.port.SandboxRemovals;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Removes the sandboxes of checks. A removal that fails, because execution is down, is noted and tried again, as for
 * the sandboxes of runs; what a crash leaves is noted when the verification is claimed again or ends without its holder.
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

    /** Notes sandboxes whose owner may be gone, for {@link #removeDue} to remove; one that is not there is no harm. */
    public void removeLater(Iterable<SandboxId> ids) {
        ids.forEach(removals::record);
    }

    /**
     * Forgets a noted removal of a sandbox that is about to be created again under this ID, which replaces what is
     * left of it: the removal would take the new one.
     */
    public void beforeCreate(SandboxId id) {
        removals.removed(id);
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
