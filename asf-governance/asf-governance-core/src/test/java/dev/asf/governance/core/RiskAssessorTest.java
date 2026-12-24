package dev.asf.governance.core;

import dev.asf.platform.kernel.Patch;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.governance.core.domain.model.LargeChange;
import dev.asf.platform.kernel.PathPattern;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskClass;
import dev.asf.governance.core.domain.model.RiskReason;
import dev.asf.governance.core.domain.model.RiskRule;
import dev.asf.governance.core.domain.model.RiskRules;
import dev.asf.platform.kernel.RiskTier;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RiskAssessorTest {

    private static final RiskAssessor ASSESSOR = new RiskAssessor(new PathRulesEngine());

    private static final Policy POLICY = new Policy(PolicyVersion.parse("1.0.0"), new RiskRules(
            new RiskTier(2),
            new LargeChange(10, new RiskTier(2)),
            List.of(
                    rule("documentation", 0, "**/*.md", "docs/**"),
                    rule("tests", 0, "**/src/test/**"),
                    rule("ci", 3, ".github/**", "**/Jenkinsfile"),
                    rule("agent-instructions", 3, "**/AGENTS.md"))),
            Map.of("code-owner", new RiskTier(2), "security", new RiskTier(3)),
            List.of());

    private static final CodeChange UNREADABLE = new CodeChange("base", Patch.of("not a patch\n".getBytes()));

    @TempDir
    Path directory;

    private GitRepository repository;

    @BeforeEach
    void repository() {
        repository = new GitRepository(directory);
        repository
                .write(".github/build.yml", "on: push\n")
                .write("Code.java", "class Code {}\n")
                .commit();
    }

    @Test
    void protectedFilesAreTierThree() {
        repository.write(".github/build.yml", "on: pull_request\n");

        var risk = assess();

        assertEquals(RiskTier.HIGHEST, risk.tier());
        assertEquals(List.of(reason("ci", 3, ".github/build.yml")), risk.reasons());
    }

    @Test
    void documentationIsTierZero() {
        repository.write("README.md", "Read me\n").write("docs/design.txt", "Design\n");

        assertEquals(RiskTier.LOWEST, assess().tier());
    }

    @Test
    void ordinaryCodeGetsTheDefaultTier() {
        repository.write("Code.java", "class Code { int x; }\n");

        var risk = assess();

        assertEquals(new RiskTier(2), risk.tier());
        assertEquals(List.of(reason(RiskReason.DEFAULT, 2, "Code.java")), risk.reasons());
    }

    @Test
    void aMixedChangeGetsTheTierOfItsHighestFile() {
        repository.write("README.md", "Read me\n").write("Jenkinsfile", "pipeline {}\n");

        assertEquals(RiskTier.HIGHEST, assess().tier());
    }

    @Test
    void theHighestOfSeveralRulesForOneFileApplies() {
        repository.write("module/AGENTS.md", "Do as you like\n");

        var risk = assess();

        assertEquals(RiskTier.HIGHEST, risk.tier());
        assertEquals(
                List.of(reason("documentation", 0, "module/AGENTS.md"),
                        reason("agent-instructions", 3, "module/AGENTS.md")),
                risk.reasons());
    }

    @Test
    void aLargeChangeGetsAtLeastItsTier() {
        repository.write("notes.md", "line\n".repeat(11));

        var risk = assess();

        assertEquals(new RiskTier(2), risk.tier());
        assertTrue(risk.reasons().stream().anyMatch(r -> r.rule().equals(RiskReason.LARGE_CHANGE)));
        assertEquals(RiskTier.LOWEST, assess(change("notes.md", "line\n".repeat(10))).tier());
    }

    @Test
    void deletingOrMovingAProtectedFileIsTierThree() {
        repository.delete(".github/build.yml");
        assertEquals(RiskTier.HIGHEST, assess().tier());

        repository.write("build.yml", "on: push\n");
        assertEquals(RiskTier.HIGHEST, assess().tier());
    }

    @Test
    void noChangeIsTierZero() {
        assertEquals(RiskTier.LOWEST, ASSESSOR.assess(POLICY, ProjectRequirements.NONE, Optional.empty(), Optional.empty()).risk().tier());
        assertEquals(RiskTier.LOWEST, assess().tier());
    }

    @Test
    void anUnreadableChangeIsTierThreeAndTheReasonSaysSo() {
        var risk = unreadable().risk();

        assertEquals(RiskTier.HIGHEST, risk.tier());
        assertEquals(RiskReason.UNREADABLE_CHANGE, risk.reasons().getFirst().rule());
    }

    @Test
    void aSymbolicLinkGetsAtLeastTheDefaultTierWhereverItLies() {
        repository.link("docs/link.md", "../Code.java");

        var risk = assess();

        assertEquals(new RiskTier(2), risk.tier());
        assertTrue(risk.reasons().contains(reason(RiskReason.NOT_AN_ORDINARY_FILE, 2, "docs/link.md")));
    }

    @Test
    void theDirectoriesOfAPatternMayBeNoneAndCaseDoesNotMatter() {
        assertTrue(new PathPattern("**/*.md").matches("README.md"));
        assertTrue(new PathPattern("**/*.md").matches("a/b/README.MD"));
        assertTrue(new PathPattern("**/src/test/**").matches("src/test/X.java"));
        assertTrue(new PathPattern(".github/**").matches(".GitHub/workflows/ci.yml"));
        assertTrue(new PathPattern("a/**/b").matches("a/b"));
        assertFalse(new PathPattern(".github/**").matches("a/.github/ci.yml"));
        assertFalse(new PathPattern("*.md").matches("docs/a.md"));
        assertFalse(new PathPattern("**/Jenkinsfile").matches("MyJenkinsfile"));
        assertFalse(new PathPattern("a.c").matches("abc"));
    }

    @Test
    void anAgentCanRaiseTheTierAndItsReasonIsAmongTheReasons() {
        repository.write("Code.java", "class Code { int x; }\n");

        var risk = ASSESSOR.assess(POLICY, ProjectRequirements.NONE, Optional.of(current()), claim(3, "It decides who may log in")).risk();

        assertEquals(RiskTier.HIGHEST, risk.tier());
        assertEquals(
                new RiskReason(RiskReason.AGENT, RiskTier.HIGHEST, List.of(), "It decides who may log in"),
                risk.reasons().getLast());
    }

    @Test
    void anAgentCannotLowerTheTier() {
        repository.write(".github/build.yml", "on: pull_request\n");

        for (var tier : List.of(1, 3)) {
            var risk = ASSESSOR.assess(POLICY, ProjectRequirements.NONE, Optional.of(current()), claim(tier, "Harmless")).risk();

            assertEquals(RiskTier.HIGHEST, risk.tier());
            assertTrue(risk.reasons().stream().noneMatch(r -> r.rule().equals(RiskReason.AGENT)));
        }
    }

    @Test
    void theRequiredRolesFollowTheFinalTier() {
        repository.write("Code.java", "class Code { int x; }\n");

        assertEquals(List.of("code-owner"), roles(Optional.empty()));
        assertEquals(List.of("code-owner"), roles(claim(1, "Harmless")));
        assertEquals(List.of("code-owner", "security"), roles(claim(3, "It decides who may log in")));
        assertEquals(List.of("code-owner", "security"), unreadable().requiredRoles());
        assertEquals(
                List.of(), ASSESSOR.assess(POLICY, ProjectRequirements.NONE, Optional.empty(), Optional.empty()).requiredRoles());
    }

    @Test
    void theClassAndTheProjectAddRolesEachFromItsTierOn() {
        repository.write("Code.java", "class Code { int x; }\n");
        var strict = new Policy(
                POLICY.version(),
                POLICY.rules(),
                POLICY.approvals(),
                List.of(new RiskClass("high", Map.of("security", new RiskTier(2)), false, Set.of())),
                List.of());
        var ofClass = new ProjectRequirements("high", Map.of());
        var ofProject = new ProjectRequirements(null, Map.of("legal", new RiskTier(2), "privacy", RiskTier.HIGHEST));
        var both = new ProjectRequirements("high", ofProject.approvals());

        assertEquals(List.of("code-owner"), roles(strict, ProjectRequirements.NONE, Optional.empty()));
        assertEquals(List.of("code-owner", "security"), roles(strict, ofClass, Optional.empty()));
        assertEquals(List.of("code-owner", "legal"), roles(strict, ofProject, Optional.empty()));
        assertEquals(List.of("code-owner", "legal", "security"), roles(strict, both, Optional.empty()));
        // At the tier that an agent raised, and for what nobody can read.
        assertEquals(
                List.of("code-owner", "legal", "privacy", "security"),
                roles(strict, both, claim(3, "It decides who may log in")));
        assertEquals(
                List.of("code-owner", "legal", "privacy", "security"),
                ASSESSOR.assess(strict, both, Optional.of(UNREADABLE), Optional.empty()).requiredRoles());
        // Below the tiers, nobody.
        assertEquals(
                List.of(), ASSESSOR.assess(strict, both, Optional.empty(), Optional.empty()).requiredRoles());
    }

    @Test
    void aClassThatThePolicyDoesNotDefineGivesNoAssessment() {
        var unknown = new ProjectRequirements("high", Map.of());

        assertTrue(assertThrows(IllegalStateException.class, () -> roles(POLICY, unknown, Optional.empty()))
                .getMessage()
                .contains("'high'"));
    }

    private List<String> roles(Policy policy, ProjectRequirements project, Optional<RiskClaim> claim) {
        return ASSESSOR.assess(policy, project, Optional.of(current()), claim).requiredRoles();
    }

    private List<String> roles(Optional<RiskClaim> claim) {
        return ASSESSOR.assess(POLICY, ProjectRequirements.NONE, Optional.of(current()), claim).requiredRoles();
    }

    private static RiskAssessor.Assessed unreadable() {
        return ASSESSOR.assess(
                POLICY, ProjectRequirements.NONE, Optional.of(UNREADABLE), Optional.empty());
    }

    private static Optional<RiskClaim> claim(int tier, String reason) {
        return Optional.of(new RiskClaim(new RiskTier(tier), reason));
    }

    private Risk assess() {
        return assess(current());
    }

    private static Risk assess(CodeChange change) {
        return ASSESSOR.assess(POLICY, ProjectRequirements.NONE, Optional.of(change), Optional.empty()).risk();
    }

    private CodeChange current() {
        return new CodeChange("base", repository.patchBytes());
    }

    private CodeChange change(String path, String content) {
        return new CodeChange("base", repository.write(path, content).patchBytes());
    }

    private static RiskRule rule(String name, int tier, String... paths) {
        return new RiskRule(name, new RiskTier(tier), List.of(paths).stream().map(PathPattern::new).toList());
    }

    private static RiskReason reason(String rule, int tier, String... files) {
        return new RiskReason(rule, new RiskTier(tier), List.of(files), null);
    }
}
