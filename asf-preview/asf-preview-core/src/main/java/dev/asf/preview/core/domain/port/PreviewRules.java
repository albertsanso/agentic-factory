package dev.asf.preview.core.domain.port;

import dev.asf.preview.core.domain.model.PreviewRule;
import java.util.Optional;

/** The repositories that say how their application starts. */
public interface PreviewRules {

    Optional<PreviewRule> of(String repository);
}
