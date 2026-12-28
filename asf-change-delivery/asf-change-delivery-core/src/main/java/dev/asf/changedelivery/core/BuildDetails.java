package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.BuildFailure;
import java.time.Instant;
import java.util.List;

/** What a person sees of a failed build. */
public record BuildDetails(
        String commit, String state, boolean repeated, List<Check> checks, Instant foundAt, Instant judgedAt) {

    public record Check(String name, String url) {}

    public static BuildDetails from(BuildFailure failure) {
        return new BuildDetails(
                failure.commit(),
                failure.state().name(),
                failure.repeated(),
                failure.checks().stream().map(check -> new Check(check.name(), check.url())).toList(),
                failure.foundAt(),
                failure.judgedAt());
    }
}
