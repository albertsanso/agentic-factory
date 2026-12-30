package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The run of a proposal ended, for the scope of an iteration or for the notes of a release: whoever asked for it knows
 * its ID, and others leave it alone. It takes the place of the events of a run, which need a
 * work item: {@code proposalId} is none. {@code outcome} is {@code SUCCEEDED}, {@code DEFECTS_FOUND} or {@code FAILED};
 * {@code reason} says why it failed, or is null.
 */
public record ProposalEnded(RunId runId, WorkItemId proposalId, String outcome, String reason, int attempts)
        implements DomainEvent {}
