package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import java.time.Instant;
import java.util.List;

/**
 * One published version as people see it, without its prompt. {@code contextTokens} is 0 if its runs get no context
 * pack, {@code produces} the type of its report, such as {@code report@1.0.0}, and {@code keepsChanges} whether what
 * it does in its sandbox is kept. {@code base}, {@code publishedBy} and {@code publishReason} are null for one from a
 * folder. {@code approval} is a {@code VersionApproval}; who decided and when is null unless a person did.
 */
public record VersionSettings(
        String version,
        String model,
        String effort,
        List<String> tools,
        int calls,
        int contextTokens,
        List<AgentRule> rules,
        String produces,
        boolean keepsChanges,
        String base,
        String publishedBy,
        Instant publishedAt,
        String publishReason,
        String approval,
        String decidedBy,
        Instant decidedAt,
        String declineReason) {

    public static VersionSettings of(PublishedVersion published) {
        var version = published.version();
        return new VersionSettings(
                version.number().toString(),
                version.model(),
                version.effort(),
                version.tools(),
                version.callLimit(),
                version.contextTokens(),
                version.rules(),
                version.produces().toString(),
                version.changes() == ChangePolicy.COLLECT,
                published.base() == null ? null : published.base().toString(),
                published.publishedBy(),
                published.publishedAt(),
                published.publishReason(),
                published.approval().name(),
                published.decidedBy(),
                published.decidedAt(),
                published.declineReason());
    }
}
