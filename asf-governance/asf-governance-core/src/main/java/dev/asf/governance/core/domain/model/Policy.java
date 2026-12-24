package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * One version of the policy about changes: the rules of the risk tiers, each approver role with the lowest tier from
 * which it must approve, the risk classes of projects, and examples of what the version is meant to say. Two versions are
 * equal if they say the same.
 */
public record Policy(
        PolicyVersion version,
        RiskRules rules,
        Map<String, RiskTier> approvals,
        List<RiskClass> classes,
        List<PolicyExample> examples) {

    /** As the workflow definitions write the roles of their gates. */
    private static final Pattern ROLE = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    /** A version without risk classes, as those from before projects are. */
    public Policy(
            PolicyVersion version, RiskRules rules, Map<String, RiskTier> approvals, List<PolicyExample> examples) {
        this(version, rules, approvals, List.of(), examples);
    }

    public Policy {
        Objects.requireNonNull(version, "version must not be null");
        Objects.requireNonNull(rules, "rules must not be null");
        approvals = Map.copyOf(approvals);
        approvals.forEach(Policy::requireApproval);
        // By name, and the examples of classes last: their order says nothing.
        classes = classes.stream().sorted(Comparator.comparing(RiskClass::name)).toList();
        if (classes.stream().map(RiskClass::name).distinct().count() != classes.size()) {
            throw new IllegalArgumentException("Two risk classes have the same name");
        }
        for (var riskClass : classes) {
            requireNothingWeaker(riskClass, approvals);
        }
        examples = examples.stream()
                .sorted(Comparator.comparing(example -> example.riskClass() != null))
                .toList();
        if (examples.stream().map(PolicyExample::name).distinct().count() != examples.size()) {
            throw new IllegalArgumentException("Two examples have the same name");
        }
        for (var example : examples) {
            if (example.riskClass() != null && find(classes, example.riskClass()).isEmpty()) {
                throw new IllegalArgumentException("Example '%s' names the risk class '%s', which the version does not define"
                        .formatted(example.name(), example.riskClass()));
            }
        }
    }

    private static void requireApproval(String role, RiskTier tier) {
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
    }

    /** It would have no effect, and look as if it had. */
    private static void requireNothingWeaker(RiskClass riskClass, Map<String, RiskTier> approvals) {
        riskClass.approvals().forEach((role, tier) -> {
            requireApproval(role, tier);
            var always = approvals.get(role);
            if (always != null && !always.atLeast(tier)) {
                throw new IllegalArgumentException(
                        "Risk class '%s' requires '%s' from %s on, but every change needs it from %s on"
                                .formatted(riskClass.name(), role, tier, always));
            }
        });
    }

    /** Empty if this version does not define the class. */
    public Optional<RiskClass> riskClass(String name) {
        return find(classes, name);
    }

    private static Optional<RiskClass> find(List<RiskClass> classes, String name) {
        return classes.stream().filter(riskClass -> riskClass.name().equals(name)).findFirst();
    }

    /**
     * The roles that must approve a change of this tier in a project of this class, in alphabetical order.
     * {@code riskClass} is null for a project without one.
     */
    public List<String> rolesAt(RiskTier tier, String riskClass) {
        if (riskClass == null) {
            return rolesAt(tier);
        }
        var strict = riskClass(riskClass)
                .orElseThrow(() -> new IllegalStateException(
                        "Policy version %s does not define the risk class '%s'".formatted(version, riskClass)));
        return Stream.concat(rolesAt(tier).stream(), required(strict.approvals(), tier)).distinct().sorted().toList();
    }

    private static Stream<String> required(Map<String, RiskTier> approvals, RiskTier tier) {
        return approvals.entrySet().stream()
                .filter(entry -> tier.atLeast(entry.getValue()))
                .map(Map.Entry::getKey);
    }

    /** The roles that must approve every change of this tier, in alphabetical order; empty if none. */
    public List<String> rolesAt(RiskTier tier) {
        return required(approvals, tier).sorted().toList();
    }
}
