package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/**
 * What a run token stands for. {@code start} names the changes of the earlier stages, or is null; it holds none of
 * their content. {@code tools}, {@code callLimit} (tool calls of one attempt) and {@code rules} are those of the agent
 * version of the run, and so is {@code contextTokens}, the limit of the context pack of the run (0: no pack, also
 * from a control plane of an older release, which sends none). {@code token} is set by whoever received the grant, from the token it asked with; the control
 * plane never sends it, and it is left out of {@link #toString()}. {@code externalTools} says for each external tool
 * of the version whether it is offered; it is empty without such tools, also from an older control plane.
 */
public record RunGrant(
        RunId runId,
        int attempt,
        String agentRole,
        String repository,
        ChangeReference start,
        boolean workspaceOpened,
        List<String> tools,
        int callLimit,
        List<ToolRule> rules,
        Integer contextTokens,
        String token,
        List<ExternalToolGrant> externalTools) {

    public RunGrant {
        contextTokens = contextTokens == null ? 0 : contextTokens;
        externalTools = externalTools == null ? List.of() : List.copyOf(externalTools);
    }

    /** A grant without external tools. */
    public RunGrant(
            RunId runId,
            int attempt,
            String agentRole,
            String repository,
            ChangeReference start,
            boolean workspaceOpened,
            List<String> tools,
            int callLimit,
            List<ToolRule> rules,
            Integer contextTokens,
            String token) {
        this(runId, attempt, agentRole, repository, start, workspaceOpened, tools, callLimit, rules, contextTokens,
                token, List.of());
    }

    /** A grant without a context pack. */
    public RunGrant(
            RunId runId,
            int attempt,
            String agentRole,
            String repository,
            ChangeReference start,
            boolean workspaceOpened,
            List<String> tools,
            int callLimit,
            List<ToolRule> rules) {
        this(runId, attempt, agentRole, repository, start, workspaceOpened, tools, callLimit, rules, 0, null);
    }

    public RunGrant withToken(String token) {
        return new RunGrant(runId, attempt, agentRole, repository, start, workspaceOpened, tools, callLimit, rules, contextTokens,
                token, externalTools);
    }

    @Override
    public String toString() {
        return "RunGrant[runId=%s, attempt=%d, agentRole=%s, repository=%s, start=%s, workspaceOpened=%s, tools=%s, callLimit=%d, rules=%s, contextTokens=%d, externalTools=%s]"
                .formatted(runId, attempt, agentRole, repository, start, workspaceOpened, tools, callLimit, rules,
                        contextTokens, externalTools);
    }
}
