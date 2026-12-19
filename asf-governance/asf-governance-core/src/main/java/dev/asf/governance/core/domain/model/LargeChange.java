package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.Objects;

/** A change that adds and removes more than {@code lines} lines gets at least this tier. */
public record LargeChange(int lines, RiskTier tier) {

    public LargeChange {
        if (lines < 1) {
            throw new IllegalArgumentException("A large change is one of more than some lines: " + lines);
        }
        Objects.requireNonNull(tier, "tier must not be null");
    }
}
