package dev.asf.changedelivery.core.domain.model;

import dev.asf.platform.kernel.WorkflowRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A release as a person submitted it for its sign-off: {@code digest} names its content, and {@code workflow} the
 * version whose rules it follows, which are kept here. {@code auditPackId} names the pack that was written for it, and
 * {@code auditPackSha256} is the hash of its manifest; both are null without one. It stays on record after it was refused or taken back.
 */
public record ReleaseSubmission(
        String digest,
        WorkflowRef workflow,
        List<String> requiredRoles,
        boolean needsSignature,
        boolean auditPack,
        String submittedBy,
        Instant submittedAt,
        List<SignOff> decisions,
        UUID auditPackId,
        String auditPackSha256) {

    /** One without an audit pack. */
    public ReleaseSubmission(
            String digest,
            WorkflowRef workflow,
            List<String> requiredRoles,
            boolean needsSignature,
            boolean auditPack,
            String submittedBy,
            Instant submittedAt,
            List<SignOff> decisions) {
        this(digest, workflow, requiredRoles, needsSignature, auditPack, submittedBy, submittedAt, decisions, null,
                null);
    }

    public ReleaseSubmission {
        Objects.requireNonNull(digest, "digest must not be null");
        Objects.requireNonNull(workflow, "workflow must not be null");
        requiredRoles = List.copyOf(requiredRoles);
        decisions = List.copyOf(decisions);
    }

    public List<String> missingRoles() {
        return requiredRoles.stream()
                .filter(role -> decisions.stream().noneMatch(d -> d.approved() && d.role().equals(role)))
                .toList();
    }

    public boolean decidedBy(String person) {
        return decisions.stream().anyMatch(decision -> decision.person().equals(person));
    }

    ReleaseSubmission with(SignOff decision) {
        var all = new ArrayList<>(decisions);
        all.add(decision);
        return new ReleaseSubmission(
                digest, workflow, requiredRoles, needsSignature, auditPack, submittedBy, submittedAt, all, auditPackId,
                auditPackSha256);
    }
}
