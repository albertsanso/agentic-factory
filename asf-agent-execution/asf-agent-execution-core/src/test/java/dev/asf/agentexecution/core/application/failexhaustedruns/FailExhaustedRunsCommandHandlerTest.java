package dev.asf.agentexecution.core.application.failexhaustedruns;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.agentexecution.core.FakeRuns;
import dev.asf.agentexecution.core.FakeToolCalls;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.Run;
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
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class FailExhaustedRunsCommandHandlerTest {

    private static final int MAX_ATTEMPTS = 3;
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private final FakeToolCalls toolCalls = new FakeToolCalls();
    private final List<String> destroyed = new ArrayList<>();
    private boolean executionDown;

    @Test
    void failsTheRunAndDestroysTheSandboxOfItsLastAttemptAfterTheUpdate() {
        var run = exhausted(true);

        handle(run);

        assertEquals(RunStatus.FAILED, run.status());
        assertEquals(List.of(new SandboxId(run.id(), MAX_ATTEMPTS) + " after " + RunStatus.FAILED), destroyed);
        assertEquals(List.of(run.id().value() + "/" + MAX_ATTEMPTS), toolCalls.deleted);
    }

    @Test
    void destroysTheSandboxAlsoWhenNoWorkspaceWasOpened() {
        var run = exhausted(false);

        handle(run);

        assertEquals(RunStatus.FAILED, run.status());
        assertEquals(1, destroyed.size());
    }

    @Test
    void failsTheRunWhenTheSandboxCannotBeRemoved() {
        executionDown = true;
        var run = exhausted(true);

        handle(run);

        assertEquals(RunStatus.FAILED, run.status());
        assertEquals(List.of(), destroyed);
    }

    @Test
    void doesNothingWithoutExhaustedRuns() {
        handle();

        assertEquals(List.of(), destroyed);
    }

    private Run exhausted(boolean workspaceOpened) {
        return Run.createExisting(
                new RunId(new UUID(0, 1)),
                new RunTask(new WorkItemId(new UUID(0, 9)), "implement", "coder", "demo", "Do it"),
                new AgentVersionNumber(1, 0, 0),
                RunStatus.RUNNING,
                MAX_ATTEMPTS,
                NOW.minusSeconds(1),
                "hash",
                workspaceOpened,
                null,
                null);
    }

    private void handle(Run... exhausted) {
        var response = new FailExhaustedRunsCommandHandler(
                        new ExhaustedRuns(List.of(exhausted)),
                        toolCalls,
                        new SandboxCleaner(new FakeSandboxes(exhausted)),
                        dev.asf.agentexecution.core.domain.port.RunTimeline.NONE,
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        MAX_ATTEMPTS)
                .handle(new FailExhaustedRunsCommand());
        assertEquals(true, response.isSuccess());
    }

    /** Hands the runs over as the repository does, in the update, before anything else follows. */
    private static class ExhaustedRuns extends FakeRuns {

        private final List<Run> exhausted;

        ExhaustedRuns(List<Run> exhausted) {
            super(null);
            this.exhausted = exhausted;
        }

        @Override
        public void updateExhausted(Instant now, int maxAttempts, Consumer<Run> change) {
            exhausted.forEach(change);
        }
    }

    private class FakeSandboxes implements SandboxApi {

        private final List<Run> runs;

        FakeSandboxes(Run... runs) {
            this.runs = List.of(runs);
        }

        @Override
        public java.util.List<dev.asf.execution.api.EgressRequest> egress(SandboxId id) {
            return java.util.List.of();
        }

        @Override
        public void destroy(SandboxId id) {
            if (executionDown) {
                throw new SandboxException(Reason.LOST, "unreachable");
            }
            var status = runs.stream().filter(run -> run.id().equals(id.runId())).findFirst().orElseThrow().status();
            destroyed.add(id + " after " + status);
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
