package dev.asf.workmanagement.core.domain.model;

import dev.asf.workmanagement.core.PlanningRefusedException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What waits for approval, as it was when a person submitted it: {@code digest} names its content. Each role is given
 * by another person; the one who submitted can be one of them. The last entry of {@code decisions} may be a refusal.
 * With {@code needsSignature} an approval counts only as a signature.
 */
public record Submission(
        String digest,
        List<String> requiredRoles,
        String submittedBy,
        Instant submittedAt,
        List<ScopeDecision> decisions,
        boolean needsSignature) {

    public Submission {
        Objects.requireNonNull(digest, "digest must not be null");
        requiredRoles = List.copyOf(requiredRoles);
        decisions = List.copyOf(decisions);
    }

    /** A submission whose approvals need no signature. */
    public Submission(
            String digest,
            List<String> requiredRoles,
            String submittedBy,
            Instant submittedAt,
            List<ScopeDecision> decisions) {
        this(digest, requiredRoles, submittedBy, submittedAt, decisions, false);
    }

    public List<String> missingRoles() {
        return requiredRoles.stream()
                .filter(role -> decisions.stream().noneMatch(d -> d.approved() && d.role().equals(role)))
                .toList();
    }

    public boolean refused() {
        return decisions.stream().anyMatch(decision -> !decision.approved());
    }

    public boolean approved() {
        return !refused() && missingRoles().isEmpty();
    }

    /** Whether this person has decided already, so that every other role needs somebody else. */
    public boolean decidedBy(String person) {
        return decisions.stream().anyMatch(decision -> decision.person().equals(person));
    }

    Submission with(ScopeDecision decision) {
        if (refused() || !missingRoles().contains(decision.role())) {
            throw PlanningRefusedException.conflict(
                    "Nobody has to decide as '%s' any more".formatted(decision.role()), null);
        }
        if (decidedBy(decision.person())) {
            throw PlanningRefusedException.conflict(
                    "You have decided already: each role needs another person", null);
        }
        var recorded = decision;
        if (needsSignature && decision.approved() && !decision.signed()) {
            throw PlanningRefusedException.forbidden(
                    "This needs a signed approval: approve it in the portal, with your password");
        }
        if (!needsSignature && decision.signed()) {
            // Nothing was asked to be signed, so nothing says that it was.
            recorded = new ScopeDecision(
                    decision.role(), decision.person(), decision.approved(), decision.comment(), decision.decidedAt());
        }
        var all = new ArrayList<>(decisions);
        all.add(recorded);
        return new Submission(digest, requiredRoles, submittedBy, submittedAt, all, needsSignature);
    }
}
