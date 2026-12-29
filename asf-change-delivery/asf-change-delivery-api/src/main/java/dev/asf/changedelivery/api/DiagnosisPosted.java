package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;

/**
 * The comment about a failed build is posted: the work is done. {@code runId} is null for a flaky build, which no
 * agent looked at; {@code number} is null for a branch, whose diagnosis the factory started itself; {@code author}
 * is the login of the author of the failed commit, or null.
 */
public record DiagnosisPosted(
        WorkItemId workItemId,
        RunId runId,
        String repository,
        String commit,
        String url,
        Integer number,
        boolean flaky,
        String author)
        implements DomainEvent {}
