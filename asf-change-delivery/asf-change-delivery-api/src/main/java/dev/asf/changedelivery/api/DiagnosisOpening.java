package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.WorkItemId;

/**
 * A diagnosis to record: of the pull request {@code number} with its {@code url}, or, without one, of the watched
 * {@code branch}, which last passed at {@code sinceCommit}, if that is known.
 */
public record DiagnosisOpening(
        WorkItemId workItemId,
        String repository,
        String commit,
        Integer number,
        String url,
        String branch,
        String sinceCommit) {}
