package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.ChangeRef;
import dev.asf.platform.kernel.RunId;
import java.util.List;

/**
 * What a run token stands for. {@code start} names the changes of the earlier stages, or is null; it holds none
 * of their content. {@code tools}, {@code callLimit} and {@code rules} are those of the agent version of the run,
 * as is {@code contextTokens}.
 * {@code externalTools} says of each external tool of the version whether it is offered to this run.
 */
public record TokenGrant(
        RunId runId,
        int attempt,
        String agentRole,
        String repository,
        ChangeRef start,
        boolean workspaceOpened,
        List<String> tools,
        int callLimit,
        List<AgentRule> rules,
        int contextTokens,
        List<ExternalToolOffer> externalTools) {}
