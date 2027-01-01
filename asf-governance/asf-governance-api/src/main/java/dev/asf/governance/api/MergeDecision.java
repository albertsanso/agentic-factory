package dev.asf.governance.api;

import java.util.List;

/**
 * Whether a change may be merged without a person: it may if there is no reason against it. {@code tier} and
 * {@code policyVersion} are what that rests on, and null where it could not be judged.
 */
public record MergeDecision(List<MergeReason> reasons, Integer tier, String policyVersion) {

    public MergeDecision {
        reasons = List.copyOf(reasons);
    }

    public boolean allowed() {
        return reasons.isEmpty();
    }
}
