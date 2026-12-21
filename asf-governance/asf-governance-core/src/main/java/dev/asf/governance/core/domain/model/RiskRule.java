package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.PathPattern;
import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Objects;

/** Files that one of these patterns matches get at least this tier. */
public record RiskRule(String name, RiskTier tier, List<PathPattern> paths) {

    public RiskRule {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A risk rule needs a name");
        }
        Objects.requireNonNull(tier, "tier must not be null");
        paths = List.copyOf(paths);
        if (paths.isEmpty()) {
            throw new IllegalArgumentException("Risk rule '%s' needs paths".formatted(name));
        }
    }

    public boolean matches(String path) {
        return paths.stream().anyMatch(pattern -> pattern.matches(path));
    }
}
