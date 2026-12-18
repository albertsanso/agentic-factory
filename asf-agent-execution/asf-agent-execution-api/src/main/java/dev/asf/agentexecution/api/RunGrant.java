package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.List;

/**
 * What a run token stands for. {@code start} names the changes of the earlier stages, or is null; it holds none of
 * their content. {@code tools}, {@code callLimit} (tool calls of one attempt) and {@code rules} are those of the agent
 * version of the run. {@code token} is set by whoever received the grant, from the token it asked with; the control
 * plane never sends it, and it is left out of {@link #toString()}.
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
        String token) {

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
        this(runId, attempt, agentRole, repository, start, workspaceOpened, tools, callLimit, rules, null);
    }

    public RunGrant withToken(String token) {
        return new RunGrant(runId, attempt, agentRole, repository, start, workspaceOpened, tools, callLimit, rules, token);
    }

    @Override
    public String toString() {
        return "RunGrant[runId=%s, attempt=%d, agentRole=%s, repository=%s, start=%s, workspaceOpened=%s, tools=%s, callLimit=%d, rules=%s]"
                .formatted(runId, attempt, agentRole, repository, start, workspaceOpened, tools, callLimit, rules);
    }
}
