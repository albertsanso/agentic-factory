package dev.asf.quality.core.domain.model;

import dev.asf.platform.kernel.PathPattern;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The policy of {@code config/quality.yaml}: from which age on the vulnerability data is old, which registries and
 * licences new dependencies may come from, and how tests are recognized.
 */
public record QualityRules(Duration maxVulnerabilityDataAge, Dependencies dependencies, List<TestRule> tests) {

    public QualityRules {
        tests = List.copyOf(tests);
    }

    /** Registries are host names; licences are SPDX identifiers. */
    public record Dependencies(Set<String> registries, Set<String> licences) {

        public Dependencies {
            registries = Set.copyOf(registries);
            licences = Set.copyOf(licences);
        }
    }

    /** How the tests of one language are recognized in the files that match {@code paths}. */
    public record TestRule(List<PathPattern> paths, Pattern test, Pattern disabled, Pattern assertion) {

        public TestRule {
            paths = List.copyOf(paths);
        }

        public boolean matches(String path) {
            return paths.stream().anyMatch(pattern -> pattern.matches(path));
        }
    }
}
