package dev.asf.agentworker.core;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentworker.core.domain.model.AgentLimits;
import dev.asf.llmgateway.api.Completion;
import dev.asf.llmgateway.api.LlmApi;
import dev.asf.llmgateway.api.LlmException;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunWorkerTest {

    private static final String DONE = """
            {"outcome": "done", "summary": "s", "output": "o"}""";

    private final FakeQueue queue = new FakeQueue();

    @Test
    void renewsTheLeaseWhileTheAgentWorks() throws Exception {
        work(_ -> {
            sleep(250);
            return new Completion(DONE, List.of(), "{}", Completion.Outcome.COMPLETED, "m", 1, 1);
        });

        assertTrue(queue.renewals.get() >= 2);
        assertEquals(List.of(new RunResult.Succeeded("s", "o")), queue.results);
    }

    @Test
    void stopsTheAgentWhenTheLeaseIsLost() throws Exception {
        queue.ours = false;
        var interrupted = new CountDownLatch(1);

        work(_ -> {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException _) {
                interrupted.countDown();
            }
            throw new IllegalStateException("interrupted");
        });

        assertTrue(interrupted.await(2, TimeUnit.SECONDS));
        assertTrue(queue.results.isEmpty());
    }

    @Test
    void leavesTheRunToAnotherAttemptWhenTheModelIsUnavailable() throws Exception {
        work(_ -> {
            throw new LlmException("overloaded", true, null);
        });

        assertTrue(queue.results.isEmpty());
    }

    @Test
    void failsTheRunWhenTheRequestIsRejected() throws Exception {
        work(_ -> {
            throw new LlmException("bad key", false, null);
        });

        assertEquals(List.of(new RunResult.Failed("bad key")), queue.results);
    }

    private void work(LlmApi llm) throws InterruptedException {
        var agent = new Agent(
                llm, _ -> Optional.of("prompt"), new FakeToolbox(), new AgentLimits(5, 1, Duration.ofMillis(1)));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            assertTrue(new RunWorker(queue, agent, executor).workOnce());
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static class FakeQueue implements RunQueue {

        final AtomicInteger renewals = new AtomicInteger();
        final List<RunResult> results = new CopyOnWriteArrayList<>();
        volatile boolean ours = true;

        @Override
        public Optional<ClaimedRun> claim() {
            var task = new AgentTask(new WorkItemId(UUID.randomUUID()), "implement", "coder", "demo", "Do it");
            return Optional.of(
                    new ClaimedRun(new RunId(UUID.randomUUID()), 1, "token", task, List.of(), Duration.ofMillis(150)));
        }

        @Override
        public boolean renew(RunId runId, int attempt) {
            renewals.incrementAndGet();
            return ours;
        }

        @Override
        public void finish(RunId runId, int attempt, RunResult result) {
            results.add(result);
        }
    }
}
