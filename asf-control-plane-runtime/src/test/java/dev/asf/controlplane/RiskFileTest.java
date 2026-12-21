package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.governance.core.RiskAssessor;
import dev.asf.governance.core.domain.model.RiskRule;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.RiskTier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RiskFileTest {

    private static final Path SHIPPED = Path.of("../config/risk.yaml");

    /** One example path for each rule of the shipped file, with the tier that it gets. */
    private static final Map<String, Map.Entry<String, Integer>> EXAMPLES = Map.of(
            "documentation", Map.entry("guides/setup.md", 0),
            "tests", Map.entry("app/src/test/java/AppTest.java", 0),
            "ci", Map.entry(".github/workflows/build.yml", 3),
            "infrastructure", Map.entry("Dockerfile", 3),
            "policy-and-ownership", Map.entry(".github/CODEOWNERS", 3),
            "agent-instructions", Map.entry("module/AGENTS.md", 3),
            "database-migrations", Map.entry("app/src/main/resources/db/migration/V1__x.sql", 3),
            "security-and-payments", Map.entry("app/src/main/java/TokenAuthenticator.java", 3));

    @TempDir
    Path directory;

    @Test
    void theShippedRulesGiveTheExpectedTiers() {
        var rules = RiskFile.read(SHIPPED);

        assertThat(rules.rules()).extracting(RiskRule::name).containsExactlyInAnyOrderElementsOf(EXAMPLES.keySet());
        for (var rule : rules.rules()) {
            var example = EXAMPLES.get(rule.name());
            assertThat(rule.matches(example.getKey())).as(rule.name()).isTrue();
            assertThat(tierOf(example.getKey())).as(example.getKey()).isEqualTo(new RiskTier(example.getValue()));
        }
        assertThat(tierOf("app/src/main/java/App.java")).isEqualTo(new RiskTier(2));
        assertThat(tierOf("pom.xml")).isEqualTo(new RiskTier(2));
        assertThat(tierOf("AGENTS.md")).isEqualTo(RiskTier.HIGHEST);
        assertThat(tierOf(".github/README.md")).isEqualTo(RiskTier.HIGHEST);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {name: a, tier: 1, paths: [x], when: now} | rule 'a': unknown setting 'when'
            {name: a, tier: 1}                        | rule 'a': 'paths' is missing
            {name: a, tier: 1, paths: []}             | rule 'a': 'paths' must be a list
            {name: a, tier: 4, paths: [x]}            | rule 'a': 'tier' must be a tier from 0 to 3
            {name: a, tier: high, paths: [x]}         | rule 'a': 'tier' must be a tier from 0 to 3
            {tier: 1, paths: [x]}                     | rule 1: 'name' is missing
            {name: a, tier: 1, paths: [/x]}           | rule 'a': a path must be a pattern
            """)
    void aWrongRuleStopsTheStartAndIsNamed(String rule, String message) throws IOException {
        var file = write("""
                default-tier: 2
                large-change: {lines: 500, tier: 2}
                rules: [%s]
                """.formatted(rule));

        assertThatThrownBy(() -> RiskFile.read(file))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(file.toString())
                .hasMessageContaining(message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            default-tier: 5      | : 'default-tier' must be a tier from 0 to 3
            default: 2           | unknown setting 'default'
            default-tier: 2      | : 'large-change' is missing
            """)
    void aWrongFileStopsTheStartAndIsNamed(String content, String message) throws IOException {
        var file = write(content.startsWith("default-tier: 5")
                ? content + "\nlarge-change: {lines: 500, tier: 2}\nrules: []\n"
                : content + "\nrules: []\n");

        assertThatThrownBy(() -> RiskFile.read(file)).hasMessageContaining(file.toString()).hasMessageContaining(message);
    }

    @Test
    void aMissingFileStopsTheStartAndIsNamed() {
        var file = directory.resolve("risk.yaml");

        assertThatThrownBy(() -> RiskFile.read(file))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The risk rules %s are missing".formatted(file));
    }

    private Path write(String content) throws IOException {
        return Files.writeString(directory.resolve("risk.yaml"), content);
    }

    /** The tier of a change that adds this file. */
    private static RiskTier tierOf(String path) {
        var patch = "diff --git a/%1$s b/%1$s\nnew file mode 100644\nindex 0000000..e69de29\n".formatted(path);
        return new RiskAssessor(RiskFile.read(SHIPPED))
                .assess(Optional.of(new CodeChange("base", Patch.of(patch.getBytes()))), Optional.empty())
                .tier();
    }
}
