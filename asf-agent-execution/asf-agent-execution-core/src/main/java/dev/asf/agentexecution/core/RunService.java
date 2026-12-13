package dev.asf.agentexecution.core;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RunService implements RunApi, RunQueue, RunAccess {

    private static final Logger log = LoggerFactory.getLogger(RunService.class);

    private final RunRepository repository;
    private final SandboxApi sandboxes;
    private final Clock clock;
    private final Duration lease;
    private final int maxAttempts;

    public RunService(
            RunRepository repository, SandboxApi sandboxes, Clock clock, Duration lease, int maxAttempts) {
        this.repository = repository;
        this.sandboxes = sandboxes;
        this.clock = clock;
        this.lease = lease;
        this.maxAttempts = maxAttempts;
    }

    @Override
    public void request(RunId runId, AgentTask task) {
        repository.insertIfAbsent(runId, task);
    }

    @Override
    public Optional<CodeChange> changes(WorkItemId workItemId) {
        return repository.changes(workItemId);
    }

    @Override
    public Optional<ClaimedRun> claim() {
        var now = clock.instant();
        repository.failExhausted(now, maxAttempts);
        var token = RunToken.create();
        return repository
                .claimNext(now, now.plus(lease), maxAttempts, RunToken.hash(token))
                .map(c -> {
                    if (c.attempt() > 1) {
                        destroy(new SandboxId(c.runId(), c.attempt() - 1));
                    }
                    return new ClaimedRun(
                            c.runId(), c.attempt(), token, c.task(), repository.outputs(c.task().workItemId()), lease);
                });
    }

    @Override
    public boolean renew(RunId runId, int attempt) {
        return repository.renew(runId, attempt, clock.instant().plus(lease));
    }

    @Override
    public Optional<RunGrant> find(String token) {
        return repository.findActive(RunToken.hash(token), clock.instant()).map(active -> {
            var claim = active.claim();
            return new RunGrant(
                    claim.runId(),
                    claim.attempt(),
                    claim.task().agentRole(),
                    claim.task().repository(),
                    repository.changes(claim.task().workItemId()).orElse(null),
                    active.workspaceOpened());
        });
    }

    @Override
    public boolean openWorkspace(RunId runId, int attempt) {
        return repository.openWorkspace(runId, attempt);
    }

    /**
     * Takes the changes from the sandbox itself, so that what is stored is what the tools did, not what the
     * agent says it did. If the sandbox cannot be read, this throws and the run stays open: the worker
     * reports again, and when that does not help the lease expires and another attempt starts over.
     */
    @Override
    public void finish(RunId runId, int attempt, RunResult result) {
        var opened = repository.workspaceOpened(runId, attempt);
        if (opened.isEmpty()) {
            return;
        }
        if (!opened.get()) {
            repository.finish(runId, attempt, result, null);
            return;
        }
        var sandbox = new SandboxId(runId, attempt);
        CodeChange changes = null;
        if (result instanceof RunResult.Succeeded) {
            try {
                changes = sandboxes
                        .changes(sandbox)
                        .map(c -> new CodeChange(c.baseCommit(), c.patch()))
                        .orElseThrow(() -> new SandboxException(
                                Reason.LOST, "The sandbox was lost before its changes were collected"));
            } catch (SandboxException e) {
                if (e.reason() != Reason.REJECTED) {
                    throw e;
                }
                result = new RunResult.Failed(e.getMessage());
            }
        }
        repository.finish(runId, attempt, result, changes);
        destroy(sandbox);
    }

    private void destroy(SandboxId sandbox) {
        try {
            sandboxes.destroy(sandbox);
        } catch (SandboxException e) {
            log.warn("Sandbox {} is left to expire: {}", sandbox, e.getMessage());
        }
    }
}
