package dev.asf.governance.core.domain.model;

import dev.asf.governance.core.Decidability;
import dev.asf.governance.core.GateRejectedException;
import dev.asf.governance.core.GateRejection;
import dev.asf.governance.core.domain.event.GateDecidedEvent;
import dev.asf.governance.core.domain.event.GateRequestedEvent;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one place where the work waits for people. It passes when each required role has approved, each
 * through another person, and it closes with the first request for changes. {@code runId} is the run that the work item
 * still waits for.
 *
 * <p>The {@link GateSubject} says who may decide. About a change, never its requester. About a specification, only its
 * requester, for the built-in role {@link #REQUESTER}. {@code changeDigest} is that of either.
 *
 * <p>With {@code needsSignature}, which the workflow of the work item says, an approval counts only as a signature.
 * A request for changes stops the work and needs none.
 */
public class Gate extends Entity {

    /** Nobody has this role: it stands for the person who asked for the work. */
    public static final String REQUESTER = "requester";

    private final UUID id;
    private final WorkItemId workItemId;
    private final String stage;
    private final RunId runId;
    private final String requester;
    private final RiskTier tier;
    private final SortedSet<String> requiredRoles;
    private final GateSubject subject;
    private final String changeDigest;
    private final Evidence evidence;
    private final Instant openedAt;
    private final List<Decision> decisions;
    private final boolean needsSignature;
    private GateStatus status;

    private Gate(
            UUID id,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            String requester,
            RiskTier tier,
            Collection<String> requiredRoles,
            GateSubject subject,
            String changeDigest,
            Evidence evidence,
            Instant openedAt,
            GateStatus status,
            List<Decision> decisions,
            boolean needsSignature) {
        this.needsSignature = needsSignature;
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.workItemId = Objects.requireNonNull(workItemId, "workItemId must not be null");
        this.stage = Objects.requireNonNull(stage, "stage must not be null");
        this.runId = Objects.requireNonNull(runId, "runId must not be null");
        this.requester = Objects.requireNonNull(requester, "requester must not be null");
        this.tier = Objects.requireNonNull(tier, "tier must not be null");
        this.requiredRoles = new TreeSet<>(requiredRoles);
        if (this.requiredRoles.isEmpty()) {
            throw new IllegalArgumentException("A gate needs at least one approver role");
        }
        this.subject = Objects.requireNonNull(subject, "subject must not be null");
        this.changeDigest = Objects.requireNonNull(changeDigest, "changeDigest must not be null");
        this.evidence = Objects.requireNonNull(evidence, "evidence must not be null");
        this.openedAt = Objects.requireNonNull(openedAt, "openedAt must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.decisions = new ArrayList<>(decisions);
    }

    public static Gate open(
            UUID id,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            String requester,
            RiskTier tier,
            Collection<String> requiredRoles,
            GateSubject subject,
            String changeDigest,
            Evidence evidence,
            Instant now) {
        return open(
                id, workItemId, stage, runId, requester, tier, requiredRoles, subject, changeDigest, evidence, now,
                false);
    }

    public static Gate open(
            UUID id,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            String requester,
            RiskTier tier,
            Collection<String> requiredRoles,
            GateSubject subject,
            String changeDigest,
            Evidence evidence,
            Instant now,
            boolean needsSignature) {
        var gate = new Gate(
                id,
                workItemId,
                stage,
                runId,
                requester,
                tier,
                requiredRoles,
                subject,
                changeDigest,
                evidence,
                now,
                GateStatus.OPEN,
                List.of(),
                needsSignature);
        gate.publishEvent(GateRequestedEvent.of(id, workItemId, stage));
        return gate;
    }

    /** A gate loaded from storage: no events. */
    public static Gate createExisting(
            UUID id,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            String requester,
            RiskTier tier,
            Collection<String> requiredRoles,
            GateSubject subject,
            String changeDigest,
            Evidence evidence,
            Instant openedAt,
            GateStatus status,
            List<Decision> decisions) {
        return createExisting(
                id, workItemId, stage, runId, requester, tier, requiredRoles, subject, changeDigest, evidence,
                openedAt, status, decisions, false);
    }

    public static Gate createExisting(
            UUID id,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            String requester,
            RiskTier tier,
            Collection<String> requiredRoles,
            GateSubject subject,
            String changeDigest,
            Evidence evidence,
            Instant openedAt,
            GateStatus status,
            List<Decision> decisions,
            boolean needsSignature) {
        return new Gate(
                id,
                workItemId,
                stage,
                runId,
                requester,
                tier,
                requiredRoles,
                subject,
                changeDigest,
                evidence,
                openedAt,
                status,
                decisions,
                needsSignature);
    }

    /** {@code approverRoles} are those that {@code approver} has; {@code change} is the digest they name. */
    public void approve(String approver, Set<String> approverRoles, String role, String change, Instant now) {
        approve(approver, approverRoles, role, change, now, null, Set.of());
    }

    /**
     * As {@link #approve(String, Set, String, String, Instant)}. {@code login} is the login of {@code approver} on
     * the platform, or null, and {@code authors} those who wrote the commits that people pushed to the change.
     */
    public void approve(
            String approver,
            Set<String> approverRoles,
            String role,
            String change,
            Instant now,
            String login,
            Set<String> authors) {
        approve(approver, approverRoles, role, change, now, login, authors, false);
    }

    /** {@code signed} is true if {@code approver} confirmed this approval with their password. */
    public void approve(
            String approver,
            Set<String> approverRoles,
            String role,
            String change,
            Instant now,
            String login,
            Set<String> authors,
            boolean signed) {
        requireDecidable(approver, approverRoles, role, change, login, authors);
        if (needsSignature && !signed) {
            throw new GateRejectedException(GateRejection.SIGNATURE_REQUIRED);
        }
        var meaning = needsSignature
                ? "I approve this %s as %s"
                        .formatted(subject == GateSubject.CHANGE ? "change" : "specification", role)
                : null;
        decisions.add(new Decision(role, approver, true, null, change, now, meaning));
        if (missingRoles().isEmpty()) {
            close(GateStatus.APPROVED, approver, null);
        }
    }

    public void requestChanges(
            String approver, Set<String> approverRoles, String role, String change, String comment, Instant now) {
        requestChanges(approver, approverRoles, role, change, comment, now, null, Set.of());
    }

    public void requestChanges(
            String approver,
            Set<String> approverRoles,
            String role,
            String change,
            String comment,
            Instant now,
            String login,
            Set<String> authors) {
        requireDecidable(approver, approverRoles, role, change, login, authors);
        if (comment == null || comment.isBlank()) {
            throw new GateRejectedException(GateRejection.NO_COMMENT);
        }
        decisions.add(new Decision(role, approver, false, comment, change, now));
        close(GateStatus.CHANGES_REQUESTED, approver, comment);
    }

    /** The work no longer needs a decision. It has no effect on a closed gate. */
    public void withdraw() {
        if (status == GateStatus.OPEN) {
            status = GateStatus.WITHDRAWN;
        }
    }

    /**
     * For which roles this person could decide now, or why for none. The list of gates and the decisions follow it,
     * so that they cannot differ. {@code login} and {@code authors} are as in {@link #approve}.
     */
    public Decidability decidableBy(String user, Set<String> userRoles, String login, Set<String> authors) {
        if (status != GateStatus.OPEN) {
            return Decidability.refused(GateRejection.CLOSED);
        }
        if (subject == GateSubject.SPECIFICATION) {
            return specificationDecidableBy(user);
        }
        if (requester.equals(user)) {
            return Decidability.refused(GateRejection.REQUESTER);
        }
        if (Collections.disjoint(userRoles, requiredRoles)) {
            return Decidability.refused(GateRejection.NOT_AN_APPROVER);
        }
        if (!authors.isEmpty()) {
            if (login == null) {
                return Decidability.refused(GateRejection.UNKNOWN_LOGIN);
            }
            // Logins on the platform do not differ by case.
            if (authors.stream().anyMatch(login::equalsIgnoreCase)) {
                return Decidability.refused(GateRejection.OWN_COMMIT);
            }
        }
        if (hasDecided(user)) {
            return Decidability.refused(GateRejection.ALREADY_APPROVED);
        }
        var roles = new TreeSet<>(missingRoles());
        roles.retainAll(userRoles);
        return roles.isEmpty()
                ? Decidability.refused(GateRejection.ROLE_NOT_MISSING)
                : new Decidability(roles, null);
    }

    /** Neither roles nor commits matter: a specification says what the requester asked for, and holds no code. */
    private Decidability specificationDecidableBy(String user) {
        if (!requester.equals(user)) {
            return Decidability.refused(GateRejection.ONLY_REQUESTER);
        }
        return missingRoles().contains(REQUESTER)
                ? new Decidability(new TreeSet<>(Set.of(REQUESTER)), null)
                : Decidability.refused(GateRejection.ROLE_NOT_MISSING);
    }

    /** Whether this person could decide now for some role. */
    public boolean canDecide(String user, Set<String> userRoles, String login, Set<String> authors) {
        return decidableBy(user, userRoles, login, authors).rejection() == null;
    }

    /** The required roles that nobody has approved for. */
    public SortedSet<String> missingRoles() {
        var missing = new TreeSet<>(requiredRoles);
        decisions.stream().filter(Decision::approved).forEach(decision -> missing.remove(decision.role()));
        return Collections.unmodifiableSortedSet(missing);
    }

    private void requireDecidable(
            String approver, Set<String> approverRoles, String role, String change, String login, Set<String> authors) {
        var decidable = decidableBy(approver, approverRoles, login, authors);
        if (decidable.rejection() != null) {
            throw new GateRejectedException(decidable.rejection());
        }
        // The person can decide for some role: what is left is about the role and the change that they name.
        if (subject == GateSubject.CHANGE && !approverRoles.contains(role)) {
            throw new GateRejectedException(GateRejection.NOT_AN_APPROVER);
        }
        if (!changeDigest.equals(change)) {
            throw new GateRejectedException(GateRejection.OTHER_CHANGE);
        }
        if (!decidable.roles().contains(role)) {
            throw new GateRejectedException(GateRejection.ROLE_NOT_MISSING);
        }
    }

    private boolean hasDecided(String user) {
        return decisions.stream().anyMatch(decision -> decision.approver().equals(user));
    }

    private void close(GateStatus closed, String approver, String comment) {
        status = closed;
        var approved = closed == GateStatus.APPROVED;
        publishEvent(GateDecidedEvent.of(
                id, workItemId, stage, runId, approved, approver, comment, openedAt,
                approved ? needsSignature : null));
    }

    public UUID id() {
        return id;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public RunId runId() {
        return runId;
    }

    public String requester() {
        return requester;
    }

    public RiskTier tier() {
        return tier;
    }

    public SortedSet<String> requiredRoles() {
        return Collections.unmodifiableSortedSet(requiredRoles);
    }

    public GateSubject subject() {
        return subject;
    }

    /** The digest of the change, or the SHA-256 of the specification, that a decision must name. */
    public String changeDigest() {
        return changeDigest;
    }

    public Evidence evidence() {
        return evidence;
    }

    public Instant openedAt() {
        return openedAt;
    }

    public GateStatus status() {
        return status;
    }

    /** Whether an approval must be a signature. */
    public boolean needsSignature() {
        return needsSignature;
    }

    /** Oldest first. */
    public List<Decision> decisions() {
        return List.copyOf(decisions);
    }
}
