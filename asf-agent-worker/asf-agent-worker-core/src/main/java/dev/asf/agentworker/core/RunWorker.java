package dev.asf.agentworker.core;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.FailureCause;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.llmgateway.api.LlmException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Takes runs from the queue one at a time and keeps the lease alive while the agent works and the result is reported. */
public class RunWorker {

    private static final Logger log = LoggerFactory.getLogger(RunWorker.class);
    private static final int REPORT_ATTEMPTS = 5;

    private final RunQueue runs;
    private final Agent agent;
    private final ExecutorService executor;
    private final Duration reportRetryDelay;

    public RunWorker(RunQueue runs, Agent agent, ExecutorService executor) {
        this(runs, agent, executor, Duration.ofSeconds(1));
    }

    /** {@code reportRetryDelay} is the pause after the first failed try to report; it grows with each try. */
    public RunWorker(RunQueue runs, Agent agent, ExecutorService executor, Duration reportRetryDelay) {
        this.runs = runs;
        this.agent = agent;
        this.executor = executor;
        this.reportRetryDelay = reportRetryDelay;
    }

    /** Returns false if there was nothing to do. */
    public boolean workOnce() throws InterruptedException {
        var claimed = runs.claim();
        if (claimed.isEmpty()) {
            return false;
        }
        var run = claimed.get();
        log.info("Run {} attempt {}: {} starts '{}'", run.runId(), run.attempt(), run.task().agentRole(), run.task().stage());
        var work = executor.submit(() -> agent.perform(run));
        try {
            var result = awaitResult(run, work);
            if (result.isPresent()) {
                reportWhileRenewing(run, result.get());
            }
        } finally {
            work.cancel(true);
        }
        return true;
    }

    /** Empty if this worker must leave the run to another attempt. */
    private Optional<RunResult> awaitResult(ClaimedRun run, Future<RunResult> work) throws InterruptedException {
        while (true) {
            try {
                return Optional.of(work.get(run.lease().toMillis() / 3, TimeUnit.MILLISECONDS));
            } catch (TimeoutException _) {
                if (!stillOurs(run)) {
                    log.warn("Run {} attempt {}: lease lost, stopping", run.runId(), run.attempt());
                    return Optional.empty();
                }
            } catch (ExecutionException e) {
                if (e.getCause() instanceof LlmException || e.getCause() instanceof ToolsUnavailableException) {
                    log.warn("Run {} attempt {}: {}", run.runId(), run.attempt(), e.getCause().getMessage());
                    return Optional.empty();
                }
                log.error("Run {} attempt {} broke", run.runId(), run.attempt(), e.getCause());
                return Optional.of(new RunResult.Failed("Agent worker error: " + e.getCause(), FailureCause.FACTORY));
            }
        }
    }

    /** If the control plane cannot be reached, keeps working: it may be back before the lease matters. */
    private boolean stillOurs(ClaimedRun run) {
        try {
            return runs.renew(run.runId(), run.attempt());
        } catch (RuntimeException e) {
            log.warn("Run {}: could not renew the lease: {}", run.runId(), e.getMessage());
            return true;
        }
    }

    /**
     * The control plane collects the changes of the run while it answers the report, which can take longer than the
     * lease. The claim is kept meanwhile, until the report is over, however it ends.
     */
    private void reportWhileRenewing(ClaimedRun run, RunResult result) throws InterruptedException {
        var renewing = executor.submit(() -> renewWhileReporting(run));
        try {
            report(run, result);
        } finally {
            renewing.cancel(true);
        }
    }

    /** A refused renewal ends this but not the report: the result is stored before the sandbox is removed. */
    private void renewWhileReporting(ClaimedRun run) {
        try {
            while (true) {
                Thread.sleep(run.lease().toMillis() / 3);
                if (!stillOurs(run)) {
                    log.info("Run {} attempt {}: claim ended while reporting", run.runId(), run.attempt());
                    return;
                }
            }
        } catch (InterruptedException _) {
            // The report is over.
        }
    }

    /** Tries several times, because a lost result means paying for the whole run again. */
    private void report(ClaimedRun run, RunResult result) throws InterruptedException {
        for (int i = 1; ; i++) {
            try {
                runs.finish(run.runId(), run.attempt(), result);
                log.info("Run {} attempt {}: {}", run.runId(), run.attempt(), result.getClass().getSimpleName());
                return;
            } catch (RuntimeException e) {
                if (i == REPORT_ATTEMPTS) {
                    throw e;
                }
                log.warn("Run {}: could not report the result, retrying: {}", run.runId(), e.getMessage());
                Thread.sleep(reportRetryDelay.multipliedBy(i));
            }
        }
    }
}
