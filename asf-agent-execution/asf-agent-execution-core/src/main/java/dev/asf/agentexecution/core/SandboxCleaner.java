package dev.asf.agentexecution.core;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Destroys sandboxes that no claim needs any more. A failure does no harm, because they expire. */
public class SandboxCleaner {

    private static final Logger log = LoggerFactory.getLogger(SandboxCleaner.class);

    private final SandboxApi sandboxes;

    public SandboxCleaner(SandboxApi sandboxes) {
        this.sandboxes = sandboxes;
    }

    public void destroy(SandboxId sandbox) {
        try {
            sandboxes.destroy(sandbox);
        } catch (SandboxException e) {
            log.warn("Sandbox {} is left to expire: {}", sandbox, e.getMessage());
        }
    }
}
