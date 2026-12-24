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
import java.util.TreeSet;

/**
 * Computes the tier of what was collected, by a policy, and which roles must approve it in a project. Two things hold under every
 * policy: a change that cannot be read is of the highest tier, and an agent's claim can only raise the tier.
 */
public class RiskAssessor {

    /** The risk, and the roles that the policy and the project require at its tier. */
    public record Assessed(Risk risk, List<String> requiredRoles) {}

    private final PolicyEngine engine;

    public RiskAssessor(PolicyEngine engine) {
        this.engine = engine;
    }

    public Assessed assess(
            Policy policy, ProjectRequirements project, Optional<CodeChange> change, Optional<RiskClaim> claim) {
        var read = change.map(c -> PatchReader.read(c.patch())).orElse(Optional.of(List.of()));
        var files = read.orElse(List.of()).stream().map(AssessedFile::of).toList();
        var decision = read.isEmpty()
                ? unreadable(policy, project.riskClass())
                : engine.decide(policy, project.riskClass(), files);
        var raised = claim.filter(c -> c.tier().compareTo(decision.tier()) > 0);
        var reasons = new ArrayList<>(decision.reasons());
        raised.ifPresent(c -> reasons.add(new RiskReason(RiskReason.AGENT, c.tier(), List.of(), c.reason())));
        var tier = raised.map(RiskClaim::tier).orElse(decision.tier());
        var required = new TreeSet<>(raised.isPresent()
                ? policy.rolesAt(tier, project.riskClass())
                : decision.requiredRoles());
        project.approvals().forEach((role, from) -> {
            if (tier.atLeast(from)) {
                required.add(role);
            }
        });
        return new Assessed(new Risk(tier, reasons, files), List.copyOf(required));
    }

    /**
     * What this policy says about a change that was assessed before, perhaps by another one. The claim of an agent is
     * left out: it is stored only where it raised the tier, so it cannot be judged by other rules. So is what the
     * project asks for by itself. A class that this version does not define demands nothing here, which shows as weaker.
     */
    public PolicyDecision replay(Policy policy, String assessedClass, Risk assessed) {
        var riskClass = assessedClass != null && policy.riskClass(assessedClass).isPresent() ? assessedClass : null;
        return assessed.ofUnreadableChange()
                ? unreadable(policy, riskClass)
                : engine.decide(policy, riskClass, assessed.files());
    }

    private static PolicyDecision unreadable(Policy policy, String riskClass) {
        return new PolicyDecision(
                RiskTier.HIGHEST,
                List.of(new RiskReason(RiskReason.UNREADABLE_CHANGE, RiskTier.HIGHEST, List.of(), null)),
                policy.rolesAt(RiskTier.HIGHEST, riskClass));
    }
}
