package dev.asf.governance.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.governance.core.domain.model.AssessedFile;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyDecision;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskReason;
import dev.asf.governance.core.domain.port.PolicyEngine;
import dev.asf.platform.kernel.PatchReader;
import dev.asf.platform.kernel.RiskTier;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Computes the tier of what was collected, by a policy, and which roles must approve it. Two things hold under every
 * policy: a change that cannot be read is of the highest tier, and an agent's claim can only raise the tier.
 */
public class RiskAssessor {

    /** The risk, and the roles that the policy requires at its tier. */
    public record Assessed(Risk risk, List<String> requiredRoles) {}

    private final PolicyEngine engine;

    public RiskAssessor(PolicyEngine engine) {
        this.engine = engine;
    }

    public Assessed assess(Policy policy, Optional<CodeChange> change, Optional<RiskClaim> claim) {
        var read = change.map(c -> PatchReader.read(c.patch())).orElse(Optional.of(List.of()));
        var files = read.orElse(List.of()).stream().map(AssessedFile::of).toList();
        var decision = read.isEmpty() ? unreadable(policy) : engine.decide(policy, files);
        var raised = claim.filter(c -> c.tier().compareTo(decision.tier()) > 0);
        var reasons = new ArrayList<>(decision.reasons());
        raised.ifPresent(c -> reasons.add(new RiskReason(RiskReason.AGENT, c.tier(), List.of(), c.reason())));
        var tier = raised.map(RiskClaim::tier).orElse(decision.tier());
        return new Assessed(
                new Risk(tier, reasons, files),
                raised.isPresent() ? policy.rolesAt(tier) : decision.requiredRoles());
    }

    /**
     * What this policy says about a change that was assessed before, perhaps by another one. The claim of an agent is
     * left out: it is stored only where it raised the tier, so it cannot be judged by other rules.
     */
    public PolicyDecision replay(Policy policy, Risk assessed) {
        return assessed.ofUnreadableChange()
                ? unreadable(policy)
                : engine.decide(policy, assessed.files());
    }

    private static PolicyDecision unreadable(Policy policy) {
        return new PolicyDecision(
                RiskTier.HIGHEST,
                List.of(new RiskReason(RiskReason.UNREADABLE_CHANGE, RiskTier.HIGHEST, List.of(), null)),
                policy.rolesAt(RiskTier.HIGHEST));
    }
}
