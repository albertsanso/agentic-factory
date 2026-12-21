package dev.asf.quality.core.domain.port;

import dev.asf.quality.core.domain.model.CoverageRule;
import java.util.Optional;

/** Which repositories say how to measure coverage, implemented by the runtime that reads its configuration. */
public interface CoverageRules {

    Optional<CoverageRule> of(String repository);
}
