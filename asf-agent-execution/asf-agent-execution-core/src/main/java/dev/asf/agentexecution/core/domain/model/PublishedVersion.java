package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.AgentVersionApprovedEvent;
import dev.asf.agentexecution.core.domain.event.AgentVersionDeclinedEvent;
import dev.asf.agentexecution.core.domain.event.AgentVersionPublishedEvent;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.albertsanso.commons.model.Entity;

/**
 * A published version with where it came from. One from a folder names no base and no person. One that a person
 * published waits for a second person if it widens what its role can do; that decision is made once.
 */
public class PublishedVersion extends Entity {

    private final AgentVersion version;
    private final AgentVersionNumber base;
    private final String publishedBy;
    private final Instant publishedAt;
    private final String publishReason;
    private VersionApproval approval;
    private String decidedBy;
    private Instant decidedAt;
    private String declineReason;

    private PublishedVersion(
            AgentVersion version,
            AgentVersionNumber base,
            String publishedBy,
            Instant publishedAt,
            String publishReason,
            VersionApproval approval) {
        this.version = Objects.requireNonNull(version, "version must not be null");
        this.base = base;
        this.publishedBy = publishedBy;
        this.publishedAt = Objects.requireNonNull(publishedAt, "publishedAt must not be null");
        this.publishReason = publishReason;
        this.approval = Objects.requireNonNull(approval, "approval must not be null");
    }

    /** By a person. {@code changed} names the settings that differ from those of {@code base}. */
    public static PublishedVersion publish(
            AgentVersion version,
            AgentVersionNumber base,
            List<String> changed,
            boolean widens,
            String actor,
            String reason,
            Instant at) {
        Objects.requireNonNull(base, "base must not be null");
        Objects.requireNonNull(actor, "actor must not be null");
        var published = new PublishedVersion(
                version, base, actor, at, reason, widens ? VersionApproval.WAITING : VersionApproval.NOT_NEEDED);
        published.publishEvent(AgentVersionPublishedEvent.of(
                version.role(), version.number().toString(), base.toString(), changed, widens, actor));
        return published;
    }

    public static PublishedVersion createExisting(
            AgentVersion version,
            AgentVersionNumber base,
            String publishedBy,
            Instant publishedAt,
            String publishReason,
            VersionApproval approval,
            String decidedBy,
            Instant decidedAt,
            String declineReason) {
        var published = new PublishedVersion(version, base, publishedBy, publishedAt, publishReason, approval);
        published.decidedBy = decidedBy;
        published.decidedAt = decidedAt;
        published.declineReason = declineReason;
        return published;
    }

    /** Why this person cannot approve it, or empty if they can. */
    public Optional<String> whyNotApproved(String actor) {
        return whyNotDecided().or(() -> actor.equals(publishedBy)
                ? Optional.of("You published %s: another operator must approve it".formatted(version))
                : Optional.empty());
    }

    /** Why it cannot be declined, or empty if any operator can, its publisher included. */
    public Optional<String> whyNotDeclined() {
        return whyNotDecided();
    }

    private Optional<String> whyNotDecided() {
        return switch (approval) {
            case WAITING -> Optional.empty();
            case NOT_NEEDED -> Optional.of("%s needs no approval".formatted(version));
            case APPROVED -> Optional.of("%s was approved by %s already".formatted(version, decidedBy));
            case DECLINED -> Optional.of("%s was declined by %s already".formatted(version, decidedBy));
        };
    }

    /** Why no run may use it, or empty if runs may. */
    public Optional<String> whyNotUsable() {
        return switch (approval) {
            case NOT_NEEDED, APPROVED -> Optional.empty();
            case WAITING -> Optional.of(
                    "%s has tools that are new to its role: it waits for the approval of a second operator"
                            .formatted(version));
            case DECLINED -> Optional.of("%s was declined by %s".formatted(version, decidedBy));
        };
    }

    public void approve(String actor, Instant at) {
        whyNotApproved(actor).ifPresent(reason -> {
            throw new IllegalStateException(reason);
        });
        decide(VersionApproval.APPROVED, actor, at);
        publishEvent(AgentVersionApprovedEvent.of(version.role(), version.number().toString(), actor));
    }

    public void decline(String actor, String reason, Instant at) {
        whyNotDeclined().ifPresent(refusal -> {
            throw new IllegalStateException(refusal);
        });
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A decline needs a reason");
        }
        decide(VersionApproval.DECLINED, actor, at);
        declineReason = reason;
        publishEvent(AgentVersionDeclinedEvent.of(version.role(), version.number().toString(), actor));
    }

    private void decide(VersionApproval decision, String actor, Instant at) {
        approval = decision;
        decidedBy = Objects.requireNonNull(actor, "actor must not be null");
        decidedAt = Objects.requireNonNull(at, "at must not be null");
    }

    public AgentVersion version() {
        return version;
    }

    /** The version that it was made from; null for one from a folder. */
    public AgentVersionNumber base() {
        return base;
    }

    /** Null for one from a folder. */
    public String publishedBy() {
        return publishedBy;
    }

    public Instant publishedAt() {
        return publishedAt;
    }

    /** Null for one from a folder. */
    public String publishReason() {
        return publishReason;
    }

    public VersionApproval approval() {
        return approval;
    }

    /** Null unless it was approved or declined. */
    public String decidedBy() {
        return decidedBy;
    }

    /** Null unless it was approved or declined. */
    public Instant decidedAt() {
        return decidedAt;
    }

    /** Only of one that was declined. */
    public String declineReason() {
        return declineReason;
    }
}
