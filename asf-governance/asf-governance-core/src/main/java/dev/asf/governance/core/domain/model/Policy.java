package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One version of the policy about changes: the rules of the risk tiers, each approver role with the lowest tier from
 * which it must approve, and examples of what the version is meant to say. Two versions are equal if they say the
 * same.
 */
public record Policy(
        PolicyVersion version, RiskRules rules, Map<String, RiskTier> approvals, List<PolicyExample> examples) {

    /** As the workflow definitions write the roles of their gates. */
    private static final Pattern ROLE = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    public Policy {
        Objects.requireNonNull(version, "version must not be null");
        Objects.requireNonNull(rules, "rules must not be null");
        approvals = Map.copyOf(approvals);
        approvals.forEach((role, tier) -> {
            if (!ROLE.matcher(role).matches()) {
                throw new IllegalArgumentException(
                        "'%s' is not an approver role in lower case, such as code-owner".formatted(role));
            }
            if (role.equals(Gate.REQUESTER)) {
                throw new IllegalArgumentException(
                        "'%s' cannot approve a change: it stands for the person who asked for it".formatted(role));
            }
            if (tier.equals(RiskTier.LOWEST)) {
                throw new IllegalArgumentException(
                        "'%s' must be required from a tier from 1 to 3 on: tier 0 needs nobody".formatted(role));
            }
        });
        examples = List.copyOf(examples);
        if (examples.stream().map(PolicyExample::name).distinct().count() != examples.size()) {
            throw new IllegalArgumentException("Two examples have the same name");
        }
    }

    /** The roles that must approve a change of this tier, in alphabetical order; empty if none. */
    public List<String> rolesAt(RiskTier tier) {
        return approvals.entrySet().stream()
                .filter(entry -> tier.atLeast(entry.getValue()))
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
    }
}
