package dev.asf.quality.core.domain.port;

import dev.asf.quality.core.domain.model.EndToEndRule;
import java.util.Optional;

/** The repositories that say how their application is tested as a whole. */
public interface EndToEndRules {

    Optional<EndToEndRule> of(String repository);
}
