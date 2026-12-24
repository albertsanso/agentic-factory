package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.LargeChange;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyExample;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.RiskClass;
import dev.asf.governance.core.domain.model.RiskRule;
import dev.asf.governance.core.domain.model.RiskRules;
import dev.asf.platform.kernel.PathPattern;
import dev.asf.platform.kernel.RiskTier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Policies for tests: a valid one, and others that differ from it in one point. */
public final class Policies {

    private Policies() {}

    /** Has the mandatory rules, documentation at tier 0 and everything else at tier 2. */
    public static Policy valid(String version) {
        return new Policy(
                PolicyVersion.parse(version),
                new RiskRules(
                        new RiskTier(2),
                        new LargeChange(500, new RiskTier(2)),
                        List.of(
                                new RiskRule("documentation", RiskTier.LOWEST, List.of(new PathPattern("**/*.md"))),
                                new RiskRule(
                                        "protected",
                                        RiskTier.HIGHEST,
                                        MandatoryRules.patterns().stream().map(PathPattern::new).toList()))),
                Map.of("code-owner", new RiskTier(2), "security", new RiskTier(3)),
                List.of(example("code", 2, List.of("App.java"), "code-owner")));
    }

    public static PolicyExample example(String name, int tier, List<String> files, String... approvals) {
        return new PolicyExample(name, files, files.size(), new RiskTier(tier), Set.of(approvals));
    }

    public static Policy withRule(Policy policy, String name, int tier, String... paths) {
        var rules = new ArrayList<>(policy.rules().rules());
        rules.removeIf(rule -> rule.name().equals(name));
        rules.add(new RiskRule(name, new RiskTier(tier), List.of(paths).stream().map(PathPattern::new).toList()));
        return withRules(policy, policy.rules().defaultTier(), rules);
    }

    public static Policy withDefault(Policy policy, int tier) {
        return withRules(policy, new RiskTier(tier), policy.rules().rules());
    }

    private static Policy withRules(Policy policy, RiskTier defaultTier, List<RiskRule> rules) {
        return new Policy(
                policy.version(),
                new RiskRules(defaultTier, policy.rules().largeChange(), rules),
                policy.approvals(),
                policy.classes(),
                policy.examples());
    }

    /** With other approvals: role and tier in turn. */
    public static Policy withApprovals(Policy policy, Object... rolesAndTiers) {
        return new Policy(
                policy.version(), policy.rules(), approvals(rolesAndTiers), policy.classes(), policy.examples());
    }

    private static Map<String, RiskTier> approvals(Object... rolesAndTiers) {
        var approvals = new LinkedHashMap<String, RiskTier>();
        for (int i = 0; i < rolesAndTiers.length; i += 2) {
            approvals.put((String) rolesAndTiers[i], new RiskTier((Integer) rolesAndTiers[i + 1]));
        }
        return approvals;
    }

    /** A class that asks for approvals only: role and tier in turn. */
    public static RiskClass riskClass(String name, Object... rolesAndTiers) {
        return new RiskClass(name, approvals(rolesAndTiers), false, Set.of());
    }

    public static Policy withClasses(Policy policy, RiskClass... classes) {
        return new Policy(policy.version(), policy.rules(), policy.approvals(), List.of(classes), policy.examples());
    }

    public static Policy withExamples(Policy policy, PolicyExample... examples) {
        return new Policy(policy.version(), policy.rules(), policy.approvals(), policy.classes(), List.of(examples));
    }
}
