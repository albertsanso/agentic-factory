package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.port.PolicyEngine;
import dev.asf.platform.kernel.RiskTier;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;

/** Whether a policy version says about its own examples what it is meant to say. */
public final class PolicyExamples {

    private PolicyExamples() {}

    /** The first example that comes out otherwise, or that there is none; empty if all come out as expected. */
    public static Optional<String> problem(PolicyEngine engine, Policy policy) {
        if (policy.examples().isEmpty()) {
            return Optional.of("Policy %s needs at least one example".formatted(policy.version()));
        }
        for (var example : policy.examples()) {
            var decision = engine.decide(policy, example.riskClass(), example.change());
            var expected = List.copyOf(new TreeSet<>(example.approvals()));
            if (!decision.tier().equals(example.tier()) || !decision.requiredRoles().equals(expected)) {
                return Optional.of("Policy %s, example '%s': expected %s, but the rules give %s"
                        .formatted(
                                policy.version(),
                                example.name(),
                                result(example.tier(), expected),
                                result(decision.tier(), decision.requiredRoles())));
            }
        }
        return Optional.empty();
    }

    private static String result(RiskTier tier, Collection<String> roles) {
        return "%s with %s".formatted(tier, roles.isEmpty() ? "no approval" : "approval by " + String.join(", ", roles));
    }
}
