package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The run of a trial ended. It takes the place of {@code RunCompleted}, {@code RunFailed} and {@code DefectsFound},
 * which need a work item: {@code trialId} is none. {@code outcome} is {@code SUCCEEDED}, {@code DEFECTS_FOUND} or
 * {@code FAILED}; {@code cause} is null unless it failed.
 */
public record TrialEnded(
        RunId runId,
        WorkItemId trialId,
        String outcome,
        FailureCause cause,
        int attempts,
        long durationMillis)
        implements DomainEvent {}
