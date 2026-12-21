package dev.asf.governance.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.platform.kernel.ChangedFile;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskReason;
import dev.asf.governance.core.domain.model.RiskRule;
import dev.asf.governance.core.domain.model.RiskRules;
import dev.asf.platform.kernel.PatchReader;
import dev.asf.platform.kernel.RiskTier;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Computes the tier of what was collected. An agent's claim can only raise it. */
public class RiskAssessor {

    private final RiskRules rules;

    public RiskAssessor(RiskRules rules) {
        this.rules = rules;
    }

    public Risk assess(Optional<CodeChange> change, Optional<RiskClaim> claim) {
        var reasons = new ArrayList<RiskReason>();
        var files = List.<ChangedFile>of();
        var read = change.map(c -> PatchReader.read(c.patch())).orElse(Optional.of(List.of()));
        if (read.isEmpty()) {
            reasons.add(new RiskReason(RiskReason.UNREADABLE_CHANGE, RiskTier.HIGHEST, List.of(), null));
        } else {
            files = read.get();
            byRules(files, reasons);
        }
        var computed = highest(reasons);
        claim.filter(c -> c.tier().compareTo(computed) > 0)
                .ifPresent(c -> reasons.add(new RiskReason(RiskReason.AGENT, c.tier(), List.of(), c.reason())));
        return new Risk(highest(reasons), reasons, files);
    }

    private void byRules(List<ChangedFile> files, List<RiskReason> reasons) {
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
    }

    private static void add(
            List<RiskReason> reasons, String rule, RiskTier tier, List<ChangedFile> files, Predicate<ChangedFile> of) {
        var matched = files.stream().filter(of).map(ChangedFile::path).toList();
        if (!matched.isEmpty()) {
            reasons.add(new RiskReason(rule, tier, matched, null));
        }
    }

    private static RiskTier highest(List<RiskReason> reasons) {
        return reasons.stream().map(RiskReason::tier).reduce(RiskTier.LOWEST, RiskTier::max);
    }
}
