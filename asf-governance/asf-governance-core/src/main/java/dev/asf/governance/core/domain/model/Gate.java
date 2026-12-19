package dev.asf.governance.core.domain.model;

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
 * Aggregate root: one place where the work on a change waits for people. It passes when each required role has
 * approved, each through another person, and it closes with the first request for changes. {@code runId} is the
 * run that the work item still waits for.
 */
public class Gate extends Entity {

    private final UUID id;
    private final WorkItemId workItemId;
    private final String stage;
    private final RunId runId;
    private final String requester;
    private final RiskTier tier;
    private final SortedSet<String> requiredRoles;
    private final String changeDigest;
    private final Evidence evidence;
    private final Instant openedAt;
    private final List<Decision> decisions;
    private GateStatus status;

    private Gate(
            UUID id,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            String requester,
            RiskTier tier,
            Collection<String> requiredRoles,
            String changeDigest,
            Evidence evidence,
            Instant openedAt,
            GateStatus status,
            List<Decision> decisions) {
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
            String changeDigest,
            Evidence evidence,
            Instant now) {
        var gate = new Gate(
                id,
                workItemId,
                stage,
                runId,
                requester,
                tier,
                requiredRoles,
                changeDigest,
                evidence,
                now,
                GateStatus.OPEN,
                List.of());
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
            String changeDigest,
            Evidence evidence,
            Instant openedAt,
            GateStatus status,
            List<Decision> decisions) {
        return new Gate(
                id,
                workItemId,
                stage,
                runId,
                requester,
                tier,
                requiredRoles,
                changeDigest,
                evidence,
                openedAt,
                status,
                decisions);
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
        requireDecidable(approver, approverRoles, role, change, login, authors);
        decisions.add(new Decision(role, approver, true, null, change, now));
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

    /** Whether this person could approve now for some role. */
    public boolean canDecide(String user, Set<String> userRoles) {
        return status == GateStatus.OPEN
                && !requester.equals(user)
                && !hasDecided(user)
                && !Collections.disjoint(userRoles, missingRoles());
    }

    /** The required roles that nobody has approved for. */
    public SortedSet<String> missingRoles() {
        var missing = new TreeSet<>(requiredRoles);
        decisions.stream().filter(Decision::approved).forEach(decision -> missing.remove(decision.role()));
        return Collections.unmodifiableSortedSet(missing);
    }

    private void requireDecidable(
            String approver, Set<String> approverRoles, String role, String change, String login, Set<String> authors) {
        if (status != GateStatus.OPEN) {
            throw new GateRejectedException(GateRejection.CLOSED);
        }
        if (requester.equals(approver)) {
            throw new GateRejectedException(GateRejection.REQUESTER);
        }
        if (!authors.isEmpty()) {
            if (login == null) {
                throw new GateRejectedException(GateRejection.UNKNOWN_LOGIN);
            }
            // Logins on the platform do not differ by case.
            if (authors.stream().anyMatch(login::equalsIgnoreCase)) {
                throw new GateRejectedException(GateRejection.OWN_COMMIT);
            }
        }
        if (!approverRoles.contains(role)) {
            throw new GateRejectedException(GateRejection.NOT_AN_APPROVER);
        }
        if (!changeDigest.equals(change)) {
            throw new GateRejectedException(GateRejection.OTHER_CHANGE);
        }
        if (!missingRoles().contains(role)) {
            throw new GateRejectedException(GateRejection.ROLE_NOT_MISSING);
        }
        if (hasDecided(approver)) {
            throw new GateRejectedException(GateRejection.ALREADY_APPROVED);
        }
    }

    private boolean hasDecided(String user) {
        return decisions.stream().anyMatch(decision -> decision.approver().equals(user));
    }

    private void close(GateStatus closed, String approver, String comment) {
        status = closed;
        publishEvent(GateDecidedEvent.of(
                id, workItemId, stage, runId, closed == GateStatus.APPROVED, approver, comment, openedAt));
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

    /** Oldest first. */
    public List<Decision> decisions() {
        return List.copyOf(decisions);
    }
}
