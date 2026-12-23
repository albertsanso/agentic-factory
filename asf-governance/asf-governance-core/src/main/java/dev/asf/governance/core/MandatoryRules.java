package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.Policy;
import dev.asf.platform.kernel.PathPattern;
import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * What every policy version must say, whoever wrote it: these files are of tier 3, and somebody must approve there.
 * It is code and not configuration, so that no change of the configuration can take it back.
 *
 * <p>The text of the patterns is compared. Whether one pattern covers another is hard to decide correctly, and an
 * example that passes proves little, so a broader pattern does not stand for a listed one: a policy keeps both.
 */
public final class MandatoryRules {

    private static final List<String> PATTERNS = List.of(
            // CI
            ".github/**",
            "**/Jenkinsfile",
            "**/.gitlab-ci.yml",
            // Infrastructure
            "**/Dockerfile",
            "**/Dockerfile.*",
            "**/*.Dockerfile",
            "**/Containerfile",
            "**/docker-compose*.yml",
            "**/docker-compose*.yaml",
            "**/compose*.yml",
            "**/compose*.yaml",
            "**/*.tf",
            "**/*.tfvars",
            "**/k8s/**",
            "**/kubernetes/**",
            "**/helm/**",
            // Policy and ownership
            "**/CODEOWNERS",
            "config/**");

    private MandatoryRules() {}

    /** The patterns that every version must have in a rule of tier 3. */
    public static List<String> patterns() {
        return PATTERNS;
    }

    /** What the policy lacks, or empty if it has everything. */
    public static Optional<String> problem(Policy policy) {
        var strict = policy.rules().rules().stream()
                .filter(rule -> rule.tier().equals(RiskTier.HIGHEST))
                .flatMap(rule -> rule.paths().stream())
                .map(PathPattern::text)
                .collect(Collectors.toSet());
        var missing = PATTERNS.stream().filter(pattern -> !strict.contains(pattern)).toList();
        if (!missing.isEmpty()) {
            return Optional.of("Policy %s must have each of these protected paths in a rule of tier 3: %s"
                    .formatted(policy.version(), String.join(", ", missing)));
        }
        if (policy.rolesAt(RiskTier.HIGHEST).isEmpty()) {
            return Optional.of("Policy %s must require at least one approver role at tier 3".formatted(policy.version()));
        }
        return Optional.empty();
    }
}
