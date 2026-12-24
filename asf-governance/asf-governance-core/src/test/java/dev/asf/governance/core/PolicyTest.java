package dev.asf.governance.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.core.domain.model.AssessedFile;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyExample;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.RiskClass;
import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What a policy version may say, and what every one must. */
class PolicyTest {

    private static final Policy VALID = Policies.valid("1.0.0");

    private final PathRulesEngine engine = new PathRulesEngine();

    @Test
    void versionsCompareByNumber() {
        assertTrue(PolicyVersion.parse("1.10.0").compareTo(PolicyVersion.parse("1.9.0")) > 0);
        assertTrue(PolicyVersion.parse("2.0.0").compareTo(PolicyVersion.parse("1.99.99")) > 0);
        assertEquals("1.10.0", PolicyVersion.parse("1.10.0").toString());
        for (var wrong : List.of("1", "1.0", "01.0.0", "1.0.0-rc1", "latest", "")) {
            assertThrows(IllegalArgumentException.class, () -> PolicyVersion.parse(wrong), wrong);
        }
    }

    @Test
    void aRoleIsRequiredFromItsTierOn() {
        assertEquals(List.of(), VALID.rolesAt(new RiskTier(1)));
        assertEquals(List.of("code-owner"), VALID.rolesAt(new RiskTier(2)));
        assertEquals(List.of("code-owner", "security"), VALID.rolesAt(new RiskTier(3)));
    }

    @Test
    void refusesApprovalsThatMeanNothing() {
        assertTrue(assertThrows(
                        IllegalArgumentException.class, () -> Policies.withApprovals(VALID, "requester", 3))
                .getMessage()
                .contains("'requester'"));
        assertTrue(assertThrows(
                        IllegalArgumentException.class, () -> Policies.withApprovals(VALID, "Code Owner", 3))
                .getMessage()
                .contains("'Code Owner'"));
        assertTrue(assertThrows(
                        IllegalArgumentException.class, () -> Policies.withApprovals(VALID, "security", 0))
                .getMessage()
                .contains("'security'"));
    }

    @Test
    void theEngineGivesTheRolesOfTheTier() {
        assertEquals(List.of(), engine.decide(VALID, null, List.of()).requiredRoles());
        assertEquals(List.of(), engine.decide(VALID, null, List.of(file("README.md", 5))).requiredRoles());
        assertEquals(List.of("code-owner"), engine.decide(VALID, null, List.of(file("README.md", 501))).requiredRoles());
        assertEquals(
                List.of("code-owner", "security"),
                engine.decide(VALID, null, List.of(file("Dockerfile", 1))).requiredRoles());
    }

    @Test
    void acceptsAValidVersionAndAStricterOne() {
        assertEquals(Optional.empty(), MandatoryRules.problem(VALID));
        assertEquals(Optional.empty(), PolicyExamples.problem(engine, VALID));

        var stricter = Policies.withRule(
                Policies.withApprovals(VALID, "code-owner", 1, "security", 2, "legal", 3), "payments", 3, "**/pay/**");
        assertEquals(Optional.empty(), MandatoryRules.problem(stricter));
    }

    @Test
    void refusesAVersionThatLeavesOutAProtectedPathOrGivesItALowerTierAndNamesIt() {
        for (var pattern : MandatoryRules.patterns()) {
            var others = MandatoryRules.patterns().stream()
                    .filter(other -> !other.equals(pattern))
                    .toArray(String[]::new);
            var without = Policies.withRule(VALID, "protected", 3, others);
            assertTrue(MandatoryRules.problem(without).orElseThrow().endsWith("tier 3: " + pattern), pattern);

            // At a lower tier, and a broader pattern in its place.
            for (var hole : List.of(
                    Policies.withRule(without, "weak", 2, pattern), Policies.withRule(without, "broad", 3, "**"))) {
                assertTrue(MandatoryRules.problem(hole).orElseThrow().contains(pattern), pattern);
            }
        }
    }

    @Test
    void refusesAVersionThatAsksNobodyAtTierThree() {
        assertTrue(MandatoryRules.problem(Policies.withApprovals(VALID))
                .orElseThrow()
                .contains("at least one approver role at tier 3"));
        assertEquals(Optional.empty(), MandatoryRules.problem(Policies.withApprovals(VALID, "security", 3)));
    }

    @Test
    void namesTheExampleThatComesOutOtherwiseWithBothResults() {
        assertEquals(
                Optional.of("Policy 1.0.0, example 'ci': expected tier 3 with approval by code-owner, security, but the "
                        + "rules give tier 2 with approval by code-owner"),
                PolicyExamples.problem(
                        engine,
                        Policies.withExamples(
                                VALID,
                                Policies.example("code", 2, List.of("App.java"), "code-owner"),
                                Policies.example("ci", 3, List.of("ci/run.sh"), "security", "code-owner"))));
        assertEquals(
                Optional.of("Policy 1.0.0, example 'docs': expected tier 0 with approval by code-owner, but the rules "
                        + "give tier 0 with no approval"),
                PolicyExamples.problem(
                        engine,
                        Policies.withExamples(VALID, Policies.example("docs", 0, List.of("a.md"), "code-owner"))));
    }

    @Test
    void refusesAVersionWithoutExamples() {
        assertTrue(PolicyExamples.problem(engine, Policies.withExamples(VALID))
                .orElseThrow()
                .contains("at least one example"));
    }

    @Test
    void aClassAddsRolesOrAsksEarlierAndNeverForLess() {
        var policy = Policies.withClasses(
                VALID, riskClass("low"), riskClass("high", "code-owner", 1, "security", 2, "legal", 3));

        assertEquals(List.of("code-owner"), policy.rolesAt(new RiskTier(2), null));
        assertEquals(List.of("code-owner"), policy.rolesAt(new RiskTier(2), "low"));
        assertEquals(List.of("code-owner"), policy.rolesAt(new RiskTier(1), "high"));
        assertEquals(List.of("code-owner", "security"), policy.rolesAt(new RiskTier(2), "high"));
        assertEquals(List.of("code-owner", "legal", "security"), policy.rolesAt(new RiskTier(3), "high"));
        // The tier that applies anyway says nothing new, and is no contradiction.
        assertEquals(1, Policies.withClasses(VALID, riskClass("same", "code-owner", 2)).classes().size());

        var weaker = assertThrows(
                IllegalArgumentException.class,
                () -> Policies.withClasses(VALID, riskClass("odd", "code-owner", 3)));
        assertEquals(
                "Risk class 'odd' requires 'code-owner' from tier 3 on, but every change needs it from tier 2 on",
                weaker.getMessage());
        assertThrows(
                IllegalArgumentException.class, () -> Policies.withClasses(VALID, riskClass("a"), riskClass("a")));
        assertThrows(
                IllegalArgumentException.class, () -> Policies.withClasses(VALID, riskClass("a", "requester", 1)));
    }

    @Test
    void anExampleOfAClassIsTestedWithWhatTheClassRequires() {
        var policy = Policies.withClasses(VALID, riskClass("high", "security", 2));
        var ofClass = new PolicyExample(
                "strict", List.of("App.java"), 1, "high", new RiskTier(2), Set.of("code-owner", "security"));
        assertEquals(Optional.empty(), PolicyExamples.problem(engine, Policies.withExamples(policy, ofClass)));

        var wrong = new PolicyExample("strict", List.of("App.java"), 1, "high", new RiskTier(2), Set.of("code-owner"));
        assertTrue(PolicyExamples.problem(engine, Policies.withExamples(policy, wrong))
                .orElseThrow()
                .contains("example 'strict'"));

        var unknown = assertThrows(IllegalArgumentException.class, () -> Policies.withExamples(VALID, ofClass));
        assertTrue(unknown.getMessage().contains("Example 'strict' names the risk class 'high'"));
    }

    private static RiskClass riskClass(String name, Object... rolesAndTiers) {
        return Policies.riskClass(name, rolesAndTiers);
    }

    private static AssessedFile file(String path, int lines) {
        return new AssessedFile(path, false, false, true, lines, 0);
    }
}
