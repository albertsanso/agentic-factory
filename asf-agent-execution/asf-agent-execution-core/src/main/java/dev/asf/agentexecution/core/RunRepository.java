package dev.asf.agentexecution.core;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RunRepository {

    record Claim(RunId runId, int attempt, AgentTask task) {}

    record ActiveRun(Claim claim, boolean workspaceOpened) {}

    void insertIfAbsent(RunId runId, AgentTask task);

    /** Fails the runs whose lease expired on their last allowed attempt, and records {@code RunFailed}. */
    void failExhausted(Instant now, int maxAttempts);

    /** Claims a queued run or one with an expired lease, and records {@code RunStarted}. */
    Optional<Claim> claimNext(Instant now, Instant leaseUntil, int maxAttempts, String tokenHash);

    /** Outputs of the finished stages of a work item, oldest first. */
    List<StageOutput> outputs(WorkItemId workItemId);

    /** The changes of the latest finished stage that had any. */
    Optional<CodeChange> changes(WorkItemId workItemId);

    boolean renew(RunId runId, int attempt, Instant leaseUntil);

    /** The running attempt with this token and an unexpired lease. {@code start} is not filled in. */
    Optional<ActiveRun> findActive(String tokenHash, Instant now);

    boolean openWorkspace(RunId runId, int attempt);

    /** Empty if the run is finished or was claimed again since. */
    Optional<Boolean> workspaceOpened(RunId runId, int attempt);

    /** Records the result, the changes if any, and the event, unless the run is finished or was claimed again since. */
    void finish(RunId runId, int attempt, RunResult result, CodeChange changes);
}
