package dev.asf.quality.core.domain.port;

import dev.asf.execution.api.SandboxId;
import java.util.List;

/** The sandboxes of checks whose removal failed, to be tried again. */
public interface SandboxRemovals {

    /** Notes a sandbox to remove, due in 30 seconds. Noting it again changes nothing. */
    void record(SandboxId id);

    /** The sandboxes that are due, each moved 30 seconds ahead so that no other caller takes it as well. */
    List<SandboxId> takeDue();

    /** Forgets a sandbox that is removed. */
    void removed(SandboxId id);
}
