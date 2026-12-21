package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.PendingRemoval;
import dev.asf.agentexecution.core.domain.port.SandboxRemovalRepository;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.RunId;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** A queue of due removals, and sandboxes that fail to be destroyed on request. */
public class FakeRemovals implements SandboxRemovalRepository {

    public final LinkedList<PendingRemoval> due = new LinkedList<>();
    public final List<String> noted = new ArrayList<>();

    @Override
    public Optional<PendingRemoval> takeDue() {
        return Optional.ofNullable(due.pollFirst());
    }

    @Override
    public void removed(RunId runId, int attempt) {
        noted.add(runId + "/" + attempt);
    }

    /** Destroys, except what is named in {@code failing}, which fails as an unreachable execution process does. */
    public static class Sandboxes implements SandboxApi {

        public final List<SandboxId> destroyed = new ArrayList<>();
        public List<dev.asf.execution.api.EgressRequest> egress = List.of();
        public boolean egressFails;
        public Set<SandboxId> failing = Set.of();

        @Override
        public java.util.List<dev.asf.execution.api.EgressRequest> egress(SandboxId id) {
            if (egressFails) {
                throw new dev.asf.execution.api.SandboxException(
                        dev.asf.execution.api.SandboxException.Reason.UNAVAILABLE, "not reachable");
            }
            return egress;
        }

        @Override
        public void destroy(SandboxId id) {
            if (failing.contains(id)) {
                throw new SandboxException(Reason.LOST, "unreachable");
            }
            destroyed.add(id);
        }

        @Override
        public void create(SandboxSpec spec) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CommandResult run(SandboxId id, Command command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<String> repositories() {
            throw new UnsupportedOperationException();
        }
    }
}
