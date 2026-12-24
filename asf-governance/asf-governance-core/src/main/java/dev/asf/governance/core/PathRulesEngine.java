package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.AssessedFile;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyDecision;
import dev.asf.governance.core.domain.model.RiskReason;
import dev.asf.governance.core.domain.model.RiskRule;
import dev.asf.governance.core.domain.port.PolicyEngine;
import dev.asf.platform.kernel.RiskTier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Evaluates the path patterns and thresholds of a policy itself, without any other engine. */
public class PathRulesEngine implements PolicyEngine {

    @Override
    public PolicyDecision decide(Policy policy, String riskClass, List<AssessedFile> files) {
        var rules = policy.rules();
        var reasons = new ArrayList<RiskReason>();
        for (var rule : rules.rules()) {
            add(reasons, rule.name(), rule.tier(), files, file -> rule.matches(file.path()));
        }
        add(reasons, RiskReason.DEFAULT, rules.defaultTier(), files, file -> rules.rules().stream()
                .noneMatch(rule -> rule.matches(file.path())));
        // A link can point to anything, wherever it lies.
        add(reasons, RiskReason.NOT_AN_ORDINARY_FILE, rules.defaultTier(), files, file -> !file.ordinary()
                && rules.rules().stream()
                        .filter(rule -> rule.matches(file.path()))
                        .map(RiskRule::tier)
                        .anyMatch(tier -> !tier.atLeast(rules.defaultTier())));
        var lines = files.stream()
                .mapToLong(file -> (long) file.addedLines() + file.removedLines())
                .sum();
        var large = rules.largeChange();
        if (lines > large.lines()) {
            reasons.add(new RiskReason(
                    RiskReason.LARGE_CHANGE,
                    large.tier(),
                    List.of(),
                    "%d lines changed, more than %d".formatted(lines, large.lines())));
        }
        var tier = reasons.stream().map(RiskReason::tier).reduce(RiskTier.LOWEST, RiskTier::max);
        return new PolicyDecision(tier, reasons, policy.rolesAt(tier, riskClass));
    }

    private static void add(
            List<RiskReason> reasons,
            String rule,
            RiskTier tier,
            List<AssessedFile> files,
            Predicate<AssessedFile> of) {
        var matched = files.stream().filter(of).map(AssessedFile::path).toList();
        if (!matched.isEmpty()) {
            reasons.add(new RiskReason(rule, tier, matched, null));
        }
    }
}
