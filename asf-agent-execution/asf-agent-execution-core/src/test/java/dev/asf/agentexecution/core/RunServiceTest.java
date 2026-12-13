package dev.asf.agentexecution.core;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How a run ends when it used a sandbox. The rest is covered by the tests of the control plane. */
class RunServiceTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final RunResult SUCCESS = new RunResult.Succeeded("s", "o");

    private final FakeRepository repository = new FakeRepository();
    private final FakeSandboxes sandboxes = new FakeSandboxes();
    private final RunService service =
            new RunService(repository, sandboxes, Clock.systemUTC(), Duration.ofSeconds(60), 3);

    @Test
    void storesTheChangesAndDestroysTheSandbox() {
        sandboxes.changes = Optional.of(new ChangeSet("abc", "diff"));

        service.finish(RUN, 1, SUCCESS);

        assertEquals(SUCCESS, repository.result);
        assertEquals(new CodeChange("abc", "diff"), repository.changes);
        assertTrue(sandboxes.destroyed);
    }

    @Test
    void keepsTheRunOpenWhenTheSandboxIsLost() {
        sandboxes.changes = Optional.empty();

        assertThrows(SandboxException.class, () -> service.finish(RUN, 1, SUCCESS));

        assertNull(repository.result);
    }

    @Test
    void failsTheRunWhenTheChangesCannotBeUsed() {
        sandboxes.failure = new SandboxException(Reason.REJECTED, "too large");

        service.finish(RUN, 1, SUCCESS);

        assertEquals(new RunResult.Failed("too large"), repository.result);
        assertNull(repository.changes);
    }

    @Test
    void ignoresAReportFromAnEarlierAttempt() {
        repository.opened = Optional.empty();

        service.finish(RUN, 1, SUCCESS);

        assertNull(repository.result);
        assertFalse(sandboxes.destroyed);
    }

    private static class FakeSandboxes implements SandboxApi {

        Optional<ChangeSet> changes = Optional.empty();
        SandboxException failure;
        boolean destroyed;

        @Override
        public void create(SandboxSpec spec) {}

        @Override
        public CommandResult run(SandboxId id, Command command) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ChangeSet> changes(SandboxId id) {
            if (failure != null) {
                throw failure;
            }
            return changes;
        }

        @Override
        public void destroy(SandboxId id) {
            destroyed = true;
        }
    }

    private static class FakeRepository implements RunRepository {

        Optional<Boolean> opened = Optional.of(true);
        RunResult result;
        CodeChange changes;

        @Override
        public void finish(RunId runId, int attempt, RunResult result, CodeChange changes) {
            this.result = result;
            this.changes = changes;
        }

        @Override
        public Optional<Boolean> workspaceOpened(RunId runId, int attempt) {
            return opened;
        }

        @Override
        public void insertIfAbsent(RunId runId, AgentTask task) {}

        @Override
        public void failExhausted(Instant now, int maxAttempts) {}

        @Override
        public Optional<Claim> claimNext(Instant now, Instant leaseUntil, int maxAttempts, String tokenHash) {
            return Optional.empty();
        }

        @Override
        public List<StageOutput> outputs(WorkItemId workItemId) {
            return List.of();
        }

        @Override
        public Optional<CodeChange> changes(WorkItemId workItemId) {
            return Optional.empty();
        }

        @Override
        public boolean renew(RunId runId, int attempt, Instant leaseUntil) {
            return false;
        }

        @Override
        public Optional<ActiveRun> findActive(String tokenHash, Instant now) {
            return Optional.empty();
        }

        @Override
        public boolean openWorkspace(RunId runId, int attempt) {
            return false;
        }
    }
}
