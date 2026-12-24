package dev.asf.agentexecution.core.application.cancelruns;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.FakeToolCalls;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.port.RunRepository;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CancelRunsCommandHandlerTest {

    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 9));

    private final Run queued = Run.createNew(new RunId(new UUID(0, 1)), task(), new AgentVersionNumber(1, 0, 0));
    private final dev.asf.agentexecution.core.FakeMerges merges = new dev.asf.agentexecution.core.FakeMerges();
    private final Run running = Run.createExisting(
            new RunId(new UUID(0, 2)), task(), new AgentVersionNumber(1, 0, 0), RunStatus.RUNNING, 2, Instant.MAX, "hash", true, null);
    private final List<SandboxId> destroyed = new ArrayList<>();
    private final FakeToolCalls toolCalls = new FakeToolCalls();
    private boolean executionDown;

    @Test
    void destroysTheSandboxOfTheCurrentAttempt() {
        handle();

        assertEquals(RunStatus.CANCELLED, queued.status());
        assertEquals(RunStatus.CANCELLED, running.status());
        assertEquals(List.of(new SandboxId(running.id(), 2)), destroyed);
        assertEquals(List.of(running.id().value() + "/2"), toolCalls.deleted);
    }

    @Test
    void succeedsWhenTheSandboxCannotBeRemoved() {
        executionDown = true;

        handle();

        assertEquals(RunStatus.CANCELLED, running.status());
    }

    private void handle() {
        merges.insertIfAbsent(dev.asf.agentexecution.core.domain.model.TaskMerge.createNew(
                new UUID(0, 7), WORK_ITEM, "implement", "T1", new RunId(new UUID(0, 8)), "demo", Instant.EPOCH));
        var response = new CancelRunsCommandHandler(
                        new FakeRepository(), toolCalls, new SandboxCleaner(new FakeSandboxes()), merges)
                .handle(new CancelRunsCommand(WORK_ITEM));
        assertEquals(true, response.isSuccess());
        assertEquals(
                dev.asf.agentexecution.core.domain.model.TaskMergeStatus.WITHDRAWN,
                merges.stored.values().iterator().next().status());
    }

    private static RunTask task() {
        return new RunTask(WORK_ITEM, "implement", "coder", "demo", "Do it");
    }

    private class FakeSandboxes implements SandboxApi {

        @Override
        public java.util.List<dev.asf.execution.api.EgressRequest> egress(SandboxId id) {
            return java.util.List.of();
        }

        @Override
        public void destroy(SandboxId id) {
            if (executionDown) {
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

    private class FakeRepository implements RunRepository {

        @Override
        public void updateUnfinished(WorkItemId workItemId, Consumer<Run> change) {
            List.of(queued, running).forEach(change);
        }

        @Override
        public void insertIfAbsent(Run run) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Run> find(RunId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Run> findByTokenHash(String tokenHash) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean update(RunId id, Predicate<Run> change) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Run> updateNextClaimable(Instant now, int maxAttempts, Consumer<Run> change) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void updateExhausted(Instant now, int maxAttempts, Consumer<Run> change) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<RiskClaim> highestRiskClaim(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }
    }
}
