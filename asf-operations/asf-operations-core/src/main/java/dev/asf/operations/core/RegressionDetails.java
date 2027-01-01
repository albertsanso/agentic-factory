package dev.asf.operations.core;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/** A regression, and who of those asked about is on call for it. */
public record RegressionDetails(
        String repository, String project, String commit, Instant deployedAt, List<String> signals, Set<String> tell) {

    public RegressionDetails {
        signals = List.copyOf(signals);
        tell = Set.copyOf(tell);
    }
}
