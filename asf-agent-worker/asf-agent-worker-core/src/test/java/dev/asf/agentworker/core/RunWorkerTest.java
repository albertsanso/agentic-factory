package dev.asf.agentworker.core;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentworker.core.domain.model.AgentLimits;
import dev.asf.agentworker.core.domain.port.Toolbox;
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
import org.junit.jupiter.api.Timeout;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Test
    void blamesTheFactoryForAnUnexpectedError() throws Exception {
        work(_ -> {
            throw new IllegalStateException("broke");
        });

        var failed = (RunResult.Failed) queue.results.getFirst();
        assertEquals(dev.asf.agentexecution.api.FailureCause.FACTORY, failed.cause());
        assertTrue(failed.reason().contains("broke"), failed.reason());
    }

    @Test
    void keepsTheRunAndReportsNothingWhileTheToolsAreDown() throws Exception {
        var toolbox = new FakeToolbox();
        var reportedWhileDown = new AtomicInteger();
        toolbox.failuresToOpen = 3;
        toolbox.onFailureToOpen = () -> reportedWhileDown.addAndGet(queue.results.size());

        work(_ -> done(), toolbox, Duration.ofMillis(1));

        assertEquals(0, toolbox.failuresToOpen);
        assertEquals(0, reportedWhileDown.get());
        assertEquals(List.of(new RunResult.Succeeded("s", "o")), queue.results);
    }

    @Test
    @Timeout(5)
    void stopsWaitingForTheToolsWhenTheLeaseIsLostBetweenTries() throws Exception {
        queue.ours = false;
        var toolbox = new FakeToolbox();
        toolbox.failuresToOpen = Integer.MAX_VALUE;

        work(_ -> done(), toolbox, Duration.ofMinutes(1));

        assertEquals(Integer.MAX_VALUE - 1, toolbox.failuresToOpen);
        assertTrue(queue.results.isEmpty());
    }

    @Test
    @Timeout(5)
    void stopsWaitingForTheToolsWhenTheLeaseIsLostWhileTheyAreBeingOpened() throws Exception {
        queue.ours = false;
        var tries = new AtomicInteger();
        // As McpToolbox does: the interrupt arrives as one more failure, with the thread's flag still set.
        Toolbox hanging = _ -> {
            tries.incrementAndGet();
            try {
                Thread.sleep(60_000);
                throw new IllegalStateException("not interrupted");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ToolsUnavailableException("interrupted", e);
            }
        };

        work(_ -> done(), hanging, Duration.ofMillis(1));

        assertEquals(1, tries.get());
        assertTrue(queue.results.isEmpty());
    }

    @Test
    @Timeout(5)
    void stopsWaitingForThePackWhenTheLeaseIsLost() throws Exception {
        queue.ours = false;
        var toolbox = new FakeToolbox();
        toolbox.failuresToPack = Integer.MAX_VALUE;

        work(_ -> done(), toolbox, Duration.ofMinutes(1));

        assertEquals(1, toolbox.packRequests.size());
        assertTrue(queue.results.isEmpty());
    }

    @Test
    void renewsTheLeaseWhileTheResultIsReported() throws Exception {
        queue.reportTakes = Duration.ofMillis(500);

        work(_ -> done());

        assertEquals(List.of(new RunResult.Succeeded("s", "o")), queue.results);
        assertTrue(queue.renewalsWhileReporting.get() >= 4, "renewals: " + queue.renewalsWhileReporting);
    }

    @Test
    void goesOnReportingWhenTheRenewalIsRefused() throws Exception {
        queue.reportTakes = Duration.ofMillis(400);
        queue.refuseWhileReporting = true;

        work(_ -> done());

        assertEquals(List.of(new RunResult.Succeeded("s", "o")), queue.results);
        assertEquals(1, queue.renewalsWhileReporting.get());
    }

    @Test
    void stopsRenewingWhenEveryTryToReportFailed() throws Exception {
        queue.reportTakes = Duration.ofMillis(100);
        queue.reportFailures = Integer.MAX_VALUE;

        assertThrows(IllegalStateException.class, () -> work(_ -> done()));

        var renewed = queue.renewals.get();
        Thread.sleep(300);
        assertEquals(renewed, queue.renewals.get());
        assertTrue(queue.results.isEmpty());
    }

    private static Completion done() {
        return new Completion(DONE, List.of(), "{}", Completion.Outcome.COMPLETED, "m", 1, 1);
    }

    private void work(LlmApi llm) throws InterruptedException {
        work(llm, new FakeToolbox(), Duration.ofMillis(1));
    }

    /** Returns only when the agent's thread has ended too, as the executor waits for it. */
    private void work(LlmApi llm, Toolbox toolbox, Duration retryDelay) throws InterruptedException {
        var agent = new Agent(llm, toolbox, new AgentLimits(5, 1, retryDelay));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            assertTrue(new RunWorker(queue, agent, executor, Duration.ofMillis(1)).workOnce());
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
        final AtomicInteger renewalsWhileReporting = new AtomicInteger();
        final List<RunResult> results = new CopyOnWriteArrayList<>();
        volatile boolean ours = true;
        volatile boolean reporting;
        volatile boolean refuseWhileReporting;
        volatile Duration reportTakes = Duration.ZERO;
        volatile int reportFailures;

        @Override
        public Optional<ClaimedRun> claim() {
            var task = new AgentTask(new WorkItemId(UUID.randomUUID()), "implement", "coder", "demo", "Do it", "prompt");
            return Optional.of(
                    new ClaimedRun(new RunId(UUID.randomUUID()), 1, "token", task, List.of(), Duration.ofMillis(150)));
        }

        @Override
        public boolean renew(RunId runId, int attempt) {
            renewals.incrementAndGet();
            if (reporting) {
                renewalsWhileReporting.incrementAndGet();
                return ours && !refuseWhileReporting;
            }
            return ours;
        }

        @Override
        public void finish(RunId runId, int attempt, RunResult result) {
            reporting = true;
            try {
                sleep(reportTakes.toMillis());
            } finally {
                reporting = false;
            }
            if (reportFailures > 0) {
                reportFailures--;
                throw new IllegalStateException("control plane unreachable");
            }
            results.add(result);
        }
    }
}
