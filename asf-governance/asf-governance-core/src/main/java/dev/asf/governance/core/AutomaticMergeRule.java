package dev.asf.governance.core;

import dev.asf.platform.kernel.RiskTier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Every condition of governance for a merge without a person, decided from stored facts alone. It answers with all
 * reasons against and not only the first; anything unknown is one.
 */
public final class AutomaticMergeRule {

    /** No policy and no project can allow a higher tier. */
    public static final RiskTier HIGHEST = new RiskTier(1);

    private AutomaticMergeRule() {}

    /**
     * {@code allowed} is the highest tier that the project lets merge, null if none. {@code tier} is the higher one of
     * the stored assessment and of the active policy, null if the change was not assessed. {@code required} are the
     * roles that must have approved it then or now, and {@code approved} those that did. {@code unverified} are the
     * stages whose verification did not pass or is missing, {@code findings} the open ones of medium severity or
     * higher, and {@code lacking} what the workflow version lacks.
     */
    public record Facts(
            boolean stopped,
            RiskTier allowed,
            RiskTier tier,
            Set<String> required,
            Set<String> approved,
            List<String> unverified,
            int findings,
            List<String> lacking,
            int waiting,
            int mostWaiting) {

        public Facts {
            required = Set.copyOf(required);
            approved = Set.copyOf(approved);
            unverified = List.copyOf(unverified);
            lacking = List.copyOf(lacking);
        }
    }

    public static List<MergeReason> reasons(Facts facts) {
        var reasons = new ArrayList<MergeReason>();
        if (facts.stopped()) {
            reasons.add(new MergeReason("STOPPED", "Automatic merging is stopped"));
        }
        if (facts.allowed() == null) {
            reasons.add(new MergeReason("NOT_ALLOWED", "The project does not let the factory merge"));
        }
        if (facts.tier() == null) {
            reasons.add(new MergeReason("NOT_ASSESSED", "The risk of the delivered change is not known"));
        } else {
            var highest = facts.allowed() == null || HIGHEST.atLeast(facts.allowed()) ? facts.allowed() : HIGHEST;
            if (highest != null && !highest.atLeast(facts.tier())) {
                reasons.add(new MergeReason(
                        "TIER",
                        "The change is of %s, and the project lets changes merge up to %s"
                                .formatted(facts.tier(), highest)));
            }
        }
        var missing = new TreeSet<>(facts.required());
        missing.removeAll(facts.approved());
        if (!missing.isEmpty()) {
            reasons.add(new MergeReason(
                    "APPROVAL_MISSING",
                    "Nobody approved this change as %s".formatted(String.join(" or ", missing))));
        }
        if (!facts.unverified().isEmpty()) {
            reasons.add(new MergeReason(
                    "NOT_VERIFIED",
                    "The verification of %s did not pass".formatted(String.join(", ", facts.unverified()))));
        }
        if (facts.findings() > 0) {
            reasons.add(new MergeReason(
                    "FINDINGS",
                    facts.findings() == 1
                            ? "1 finding of medium severity or higher is open"
                            : "%d findings of medium severity or higher are open".formatted(facts.findings())));
        }
        facts.lacking().forEach(lacking -> reasons.add(new MergeReason("WORKFLOW", lacking)));
        if (facts.waiting() >= facts.mostWaiting()) {
            reasons.add(new MergeReason(
                    "REVIEWS_WAITING",
                    "%d merged changes of the project wait for their review".formatted(facts.waiting())));
        }
        return reasons;
    }
}
