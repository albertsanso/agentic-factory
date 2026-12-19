package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Objects;

/**
 * The rules by which the tier of a change is computed. A file that no rule matches gets {@code defaultTier};
 * the order of the rules has no meaning.
 */
public record RiskRules(RiskTier defaultTier, LargeChange largeChange, List<RiskRule> rules) {

    public RiskRules {
        Objects.requireNonNull(defaultTier, "defaultTier must not be null");
        Objects.requireNonNull(largeChange, "largeChange must not be null");
        rules = List.copyOf(rules);
        if (rules.stream().map(RiskRule::name).distinct().count() != rules.size()) {
            throw new IllegalArgumentException("Two risk rules have the same name");
        }
    }
}
