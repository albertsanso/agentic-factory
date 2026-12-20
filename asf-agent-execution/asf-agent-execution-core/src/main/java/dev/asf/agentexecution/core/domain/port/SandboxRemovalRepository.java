package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.PendingRemoval;
import dev.asf.platform.kernel.RunId;
import java.util.Optional;

/** The sandboxes that no claim needs any more and whose removal has to be tried until it succeeds. */
public interface SandboxRemovalRepository {

    /** Takes no row. For callers that do not keep track. */
    SandboxRemovalRepository NONE = new SandboxRemovalRepository() {
        @Override
        public Optional<PendingRemoval> takeDue() {
            return Optional.empty();
        }

        @Override
        public void removed(RunId runId, int attempt) {}
    };

    /**
     * Takes the next removal that is due and makes it due again 30 seconds later, so that neither a second caller
     * nor this one takes it before then if its removal fails or hangs. Empty if none is due.
     */
    Optional<PendingRemoval> takeDue();

    /**
     * Notes that the sandbox was removed. The row stays until two minutes after it was recorded, to catch a sandbox
     * that was still being created when its claim ended; a removal after that deletes it.
     */
    void removed(RunId runId, int attempt);
}
