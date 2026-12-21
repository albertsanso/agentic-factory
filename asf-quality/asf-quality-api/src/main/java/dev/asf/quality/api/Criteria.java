package dev.asf.quality.api;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import java.util.Set;

/** The exit criteria of a stage; {@code minCoverage} is null if the stage asks for none. */
public record Criteria(Set<QualityCheck> checks, Severity failOn, Integer minCoverage) {

    public Criteria {
        checks = Set.copyOf(checks);
    }
}
