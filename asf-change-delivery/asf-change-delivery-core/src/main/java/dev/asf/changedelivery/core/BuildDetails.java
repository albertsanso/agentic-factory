package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.BuildFailure;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import dev.asf.platform.kernel.WorkItemId;

/** What a person sees of a failed build. */
public record BuildDetails(
        String commit,
        String state,
        boolean repeated,
        List<Check> checks,
        Instant foundAt,
        Instant judgedAt,
        UUID workItemId) {

    public record Check(String name, String url) {}

    /** {@code workItem} is that of the diagnosis of the commit, or null. */
    public static BuildDetails from(BuildFailure failure, WorkItemId workItem) {
        return new BuildDetails(
                failure.commit(),
                failure.state().name(),
                failure.repeated(),
                failure.checks().stream().map(check -> new Check(check.name(), check.url())).toList(),
                failure.foundAt(),
                failure.judgedAt(),
                workItem == null ? null : workItem.value());
    }
}
