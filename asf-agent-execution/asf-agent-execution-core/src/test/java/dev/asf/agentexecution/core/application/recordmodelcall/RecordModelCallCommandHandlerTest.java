package dev.asf.agentexecution.core.application.recordmodelcall;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.event.ModelUsageRecordedEvent;
import dev.asf.agentexecution.core.domain.model.Cost;
import dev.asf.agentexecution.core.domain.model.ModelCall;
import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.Redaction;
import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.UsageLine;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class RecordModelCallCommandHandlerTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final WorkItemId WORK_ITEM = new WorkItemId(new UUID(0, 9));
    private static final ModelUsage USAGE =
            new ModelUsage("claude-opus-5-5", 10, 20, 30, 40, 50, new BigDecimal("0.001"));

    private final List<ModelCall> stored = new ArrayList<>();
    private Run run;

    @ParameterizedTest
    @EnumSource(RunStatus.class)
    void storesACallWithOneEventWhateverTheStateOfTheRun(RunStatus status) {
        run = run(status);

        assertTrue(record(RUN));

        var call = stored.getFirst();
        assertEquals(List.of(USAGE), call.usages());
        assertEquals(1, call.getEvents().size());
        var event = (ModelUsageRecordedEvent) call.getEvents().getFirst();
        assertEquals(call.id(), event.callId());
        assertEquals(RUN, event.runId());
        assertEquals(WORK_ITEM, event.workItemId());
        assertEquals("implement", event.stage());
        assertEquals("coder", event.agentRole());
        assertEquals(List.of(USAGE), event.usages());
    }

    @Test
    void refusesAnUnknownRun() {
        run = run(RunStatus.RUNNING);

        assertFalse(record(new RunId(new UUID(0, 2))));

        assertEquals(List.of(), stored);
    }

    @Test
    void storesTheRedactionsOnceEachAndPutsThemInTheEvent() {
        run = run(RunStatus.RUNNING);
        var secret = new Redaction("call-1", "aws-access-key");
        var prompt = new Redaction("prompt", "email");

        new RecordModelCallCommandHandler(new Runs(), new Calls())
                .handle(new RecordModelCallCommand(
                        UUID.randomUUID(), RUN, Instant.EPOCH, List.of(USAGE), List.of(secret, prompt, secret)));

        var call = stored.getFirst();
        assertEquals(List.of(secret, prompt), call.redactions());
        assertEquals(
                List.of(secret, prompt),
                ((ModelUsageRecordedEvent) call.getEvents().getFirst()).redactions());
    }

    @Test
    void aCallWithoutRedactionsHasNone() {
        run = run(RunStatus.RUNNING);

        assertTrue(record(RUN));

        assertEquals(List.of(), stored.getFirst().redactions());
        assertEquals(List.of(), ((ModelUsageRecordedEvent) stored.getFirst().getEvents().getFirst()).redactions());
    }

    @Test
    void keepsTheContentOnTheCallWithTheWorkItemOfTheRunAndOutOfTheEvent() {
        run = run(RunStatus.RUNNING);
        var content = new RecordModelCallCommand.Content(2, 3, null, "{\"turns\":[\"marker\"]}");

        new RecordModelCallCommandHandler(new Runs(), new Calls())
                .handle(new RecordModelCallCommand(
                        UUID.randomUUID(), RUN, Instant.EPOCH, List.of(USAGE), List.of(), content));

        var call = stored.getFirst();
        assertEquals(WORK_ITEM, call.content().workItemId());
        assertEquals(2, call.content().attempt());
        assertEquals(3, call.content().firstTurn());
        assertEquals("{\"turns\":[\"marker\"]}", call.content().body());
        assertEquals(64, call.content().sha256().length());
        assertFalse(call.getEvents().getFirst().toString().contains("marker"));
    }

    @Test
    void aReportWithoutContentIsRecordedWithoutIt() {
        run = run(RunStatus.RUNNING);

        assertTrue(record(RUN));

        assertEquals(null, stored.getFirst().content());
    }

    private boolean record(RunId runId) {
        return new RecordModelCallCommandHandler(new Runs(), new Calls())
                .handle(new RecordModelCallCommand(UUID.randomUUID(), runId, Instant.EPOCH, List.of(USAGE), List.of()))
                .isSuccess();
    }

    private static Run run(RunStatus status) {
        var task = new RunTask(WORK_ITEM, "implement", "coder", "demo", "Do it");
        return Run.createExisting(RUN, task, new AgentVersionNumber(1, 0, 0), status, 1, Instant.MAX, "hash", true, null);
    }

    private class Calls implements ModelCallRepository {

        @Override
        public java.util.Map<dev.asf.platform.kernel.WorkItemId, dev.asf.agentexecution.core.domain.model.Cost>
                costOfWorkItems(java.util.Collection<dev.asf.platform.kernel.WorkItemId> workItemIds) {
            throw new UnsupportedOperationException();
        }


        @Override
        public Cost costOfRun(RunId runId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Cost costOfWorkItem(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void insertIfAbsent(ModelCall call) {
            stored.add(call);
        }

        @Override
        public List<UsageLine> usage(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }
    }

    private class Runs implements RunRepository {

        @Override
        public Optional<Run> find(RunId id) {
            return Optional.of(run).filter(found -> found.id().equals(id));
        }

        @Override
        public void insertIfAbsent(Run run) {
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
        public void updateUnfinished(WorkItemId workItemId, Consumer<Run> change) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<RiskClaim> highestRiskClaim(WorkItemId workItemId) {
            throw new UnsupportedOperationException();
        }
    }
}
