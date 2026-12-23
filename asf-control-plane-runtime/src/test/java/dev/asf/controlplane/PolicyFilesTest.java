package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.governance.core.MandatoryRules;
import dev.asf.governance.core.PathRulesEngine;
import dev.asf.governance.core.PolicyExamples;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.RiskReason;
import dev.asf.governance.core.domain.model.RiskRule;
import dev.asf.platform.kernel.RiskTier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PolicyFilesTest {

    private static final Path SHIPPED = Path.of("../config/policies");

    private static final String POLICY = """
            default-tier: 2
            large-change: {lines: 500, tier: 2}
            rules: []
            approvals: {code-owner: 2}
            """;

    private static final String TESTS = """
            tests:
              - {name: code, files: [App.java], tier: 2, approvals: [code-owner]}
            """;

    @TempDir
    Path directory;

    @Test
    void theShippedVersionIsValidAndAsksTheRolesOfTheShippedGates() throws IOException {
        var shipped = shipped();

        assertThat(MandatoryRules.problem(shipped)).isEmpty();
        assertThat(PolicyExamples.problem(new PathRulesEngine(), shipped)).isEmpty();
        assertThat(shipped.version()).hasToString("1.0.0");
        assertThat(shipped.approvals())
                .isEqualTo(Map.of("code-owner", new RiskTier(2), "security", new RiskTier(3)));
    }

    @Test
    void theShippedExamplesShowEveryRuleTheDefaultAndALargeChange() throws IOException {
        var shipped = shipped();

        var shown = shipped.examples().stream()
                .flatMap(example -> new PathRulesEngine().decide(shipped, example.change()).reasons().stream())
                .map(RiskReason::rule)
                .collect(Collectors.toSet());

        assertThat(shown)
                .containsAll(shipped.rules().rules().stream().map(RiskRule::name).toList())
                .contains(RiskReason.DEFAULT, RiskReason.LARGE_CHANGE);
    }

    @Test
    void readsEachFolderAsAVersionAndNoHiddenFile() throws IOException {
        write("1.0.0", POLICY, TESTS);
        write("1.10.0", POLICY, TESTS.replace("tier: 2", "lines: 7, tier: 2"));
        Files.writeString(directory.resolve(".DS_Store"), "");

        var policies = PolicyFiles.read(directory);

        assertThat(policies).extracting(policy -> policy.version().toString()).containsExactly("1.0.0", "1.10.0");
        // One line per file unless the example says otherwise.
        assertThat(policies).extracting(policy -> policy.examples().getFirst().lines()).containsExactly(1, 7);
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
        write("1.0.0", POLICY.replace("rules: []", "rules: [%s]".formatted(rule)), TESTS);

        refused("1.0.0/policy.yaml", message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            {Code Owner: 2}    | 'Code Owner' is not an approver role
            {requester: 2}     | 'requester' cannot approve a change
            {security: 0}      | 'approvals': 'security' must be required from a tier from 1 to 3 on
            {security: 4}      | 'approvals': 'security' must be required from a tier from 1 to 3 on
            {security: high}   | 'approvals': 'security' must be required from a tier from 1 to 3 on
            {3: 3}             | 'approvals': '3' is not an approver role
            [security]         | 'approvals': must name approver roles
            """)
    void aWrongApprovalStopsTheStartAndNamesTheRole(String approvals, String message) throws IOException {
        write("1.0.0", POLICY.replace("{code-owner: 2}", approvals), TESTS);

        refused("1.0.0/policy.yaml", message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {name: a, files: [x], tier: 2}                             | test 'a': 'approvals' is missing
            {name: a, files: [], tier: 2, approvals: []}               | test 'a': 'files' must be a list
            {name: a, files: [x], tier: 5, approvals: []}              | test 'a': 'tier' must be a tier from 0 to 3
            {name: a, files: [x], tier: 2, approvals: none}            | test 'a': 'approvals' must be a list
            {name: a, files: [x], lines: 0, tier: 2, approvals: []}    | test 'a': 'lines' must be a whole number
            {name: a, files: [x], tier: 2, approvals: [], because: x}  | test 'a': unknown setting 'because'
            {files: [x], tier: 2, approvals: []}                       | test 1: 'name' is missing
            """)
    void aWrongExampleStopsTheStartAndIsNamed(String example, String message) throws IOException {
        write("1.0.0", POLICY, "tests: [%s]\n".formatted(example));

        refused("1.0.0/tests.yaml", message);
    }

    @Test
    void whatIsMissingUnknownOrDoubledStopsTheStartAndIsNamed() throws IOException {
        for (var wrong : Map.of(
                        POLICY.replace("default-tier: 2", "default-tier: 5"),
                        "'default-tier' must be a tier from 0 to 3",
                        POLICY.replace("default-tier", "default"),
                        "unknown setting 'default'",
                        POLICY.replace("approvals: {code-owner: 2}\n", ""),
                        "'approvals' is missing",
                        POLICY.replace("lines: 500", "lines: 0"),
                        "'lines' must be a whole number above zero",
                        POLICY + "rules: []\n",
                        "duplicate key rules",
                        POLICY.replace(
                                "rules: []", "rules: [{name: a, tier: 1, paths: [x]}, {name: a, tier: 2, paths: [y]}]"),
                        "there are two rules 'a'")
                .entrySet()) {
            write("1.0.0", wrong.getKey(), TESTS);
            refused("1.0.0/policy.yaml", wrong.getValue());
        }
        for (var wrong : Map.of(
                        "tests: []\n",
                        "'tests' must be a list with at least one example",
                        "examples: []\n",
                        "unknown setting 'examples'",
                        TESTS + TESTS.replace("tests:\n", ""),
                        "there are two tests 'code'")
                .entrySet()) {
            write("1.0.0", POLICY, wrong.getKey());
            refused("1.0.0/tests.yaml", wrong.getValue());
        }
    }

    @Test
    void aMissingFileOrAMisplacedOneStopsTheStartAndIsNamed() throws IOException {
        var folder = write("1.0.0", POLICY, TESTS);
        for (var name : List.of("policy.yaml", "tests.yaml")) {
            var content = Files.readString(folder.resolve(name));
            Files.delete(folder.resolve(name));
            refused("1.0.0/" + name, "is missing");
            Files.writeString(folder.resolve(name), content);
        }
        write("next", POLICY, TESTS);
        refused("next", "'next' is not a version of the form 1.2.3");
        Files.delete(directory.resolve("next/policy.yaml"));
        Files.delete(directory.resolve("next/tests.yaml"));
        Files.delete(directory.resolve("next"));

        Files.writeString(directory.resolve("policy.yaml"), POLICY);
        refused("policy.yaml", "holds one folder per version");

        assertThatThrownBy(() -> PolicyFiles.read(directory.resolve("nowhere")))
                .hasMessage("The directory of the policies %s is missing".formatted(directory.resolve("nowhere")));
    }

    private void refused(String file, String message) {
        assertThatThrownBy(() -> PolicyFiles.read(directory))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(directory.resolve(file).toString())
                .hasMessageContaining(message);
    }

    private Path write(String version, String policy, String tests) throws IOException {
        var folder = Files.createDirectories(directory.resolve(version));
        Files.writeString(folder.resolve("policy.yaml"), policy);
        Files.writeString(folder.resolve("tests.yaml"), tests);
        return folder;
    }

    private static Policy shipped() throws IOException {
        return PolicyFiles.read(SHIPPED).stream()
                .filter(policy -> policy.version().toString().equals("1.0.0"))
                .findFirst()
                .orElseThrow();
    }
}
