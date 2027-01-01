package dev.asf.governance.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AutomaticMergeRuleTest {

    private boolean stopped;
    private RiskTier allowed = new RiskTier(1);
    private RiskTier tier = new RiskTier(1);
    private Set<String> required = Set.of("code-owner");
    private Set<String> approved = Set.of("code-owner");
    private List<String> unverified = List.of();
    private int findings;
    private List<String> lacking = List.of();
    private int waiting = 9;

    @Test
    void allowsAChangeThatMeetsEveryCondition() {
        assertEquals(List.of(), codes());
    }

    @Test
    void eachConditionAloneHoldsTheMerge() {
        stopped = true;
        assertEquals(List.of("STOPPED"), codes());
        stopped = false;

        allowed = null;
        assertEquals(List.of("NOT_ALLOWED"), codes());
        allowed = RiskTier.LOWEST;
        assertEquals(List.of("TIER"), codes());
        allowed = new RiskTier(1);

        tier = null;
        assertEquals(List.of("NOT_ASSESSED"), codes());
        tier = new RiskTier(1);

        approved = Set.of();
        assertEquals(List.of("APPROVAL_MISSING"), codes());
        approved = required;

        unverified = List.of("test");
        assertEquals(List.of("NOT_VERIFIED"), codes());
        unverified = List.of();

        findings = 1;
        assertEquals(List.of("FINDINGS"), codes());
        findings = 0;

        lacking = List.of("no stage has the check 'code'");
        assertEquals(List.of("WORKFLOW"), codes());
        lacking = List.of();

        waiting = 10;
        assertEquals(List.of("REVIEWS_WAITING"), codes());
    }

    @Test
    void namesEveryReasonAndNotOnlyTheFirst() {
        stopped = true;
        tier = new RiskTier(2);
        approved = Set.of();
        unverified = List.of("test");
        findings = 3;
        lacking = List.of("lacks");
        waiting = 12;

        assertEquals(
                List.of("STOPPED", "TIER", "APPROVAL_MISSING", "NOT_VERIFIED", "FINDINGS", "WORKFLOW",
                        "REVIEWS_WAITING"),
                codes());
    }

    @Test
    void noProjectRaisesTheHighestTier() {
        allowed = new RiskTier(3);
        tier = new RiskTier(2);

        assertEquals(List.of("TIER"), codes());
    }

    private List<String> codes() {
        return AutomaticMergeRule.reasons(new AutomaticMergeRule.Facts(
                        stopped, allowed, tier, required, approved, unverified, findings, lacking, waiting, 10))
                .stream()
                .map(MergeReason::code)
                .toList();
    }
}
