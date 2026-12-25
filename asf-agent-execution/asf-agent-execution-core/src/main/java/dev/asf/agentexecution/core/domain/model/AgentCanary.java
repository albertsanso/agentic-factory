package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.AgentCanaryEndedEvent;
import dev.asf.agentexecution.core.domain.event.AgentCanaryStartedEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * A version of a role that gets the new work of some repositories, while all other work gets the released one. It
 * keeps the limits that it started with, and once it has ended it stays as it is. {@code figures} are those at its end
 * and null while it runs.
 */
public class AgentCanary extends Entity {

    private final UUID id;
    private final String role;
    private final AgentVersionNumber version;
    private final List<String> repositories;
    private final CanaryRules rules;
    private final BigDecimal limitUsd;
    private final String startedBy;
    private final Instant startedAt;
    private final String reason;
    private final boolean evaluated;
    private CanaryStatus status;
    private CanaryLimit exceeded;
    private CanaryFigures figures;
    private String endedBy;
    private Instant endedAt;
    private String endReason;
    private Instant readyAt;

    private AgentCanary(
            UUID id,
            String role,
            AgentVersionNumber version,
            List<String> repositories,
            CanaryRules rules,
            BigDecimal limitUsd,
            String startedBy,
            Instant startedAt,
            String reason,
            boolean evaluated,
            CanaryStatus status) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.role = Objects.requireNonNull(role, "role must not be null");
        this.version = Objects.requireNonNull(version, "version must not be null");
        this.repositories = List.copyOf(repositories);
        this.rules = Objects.requireNonNull(rules, "rules must not be null");
        this.limitUsd = Objects.requireNonNull(limitUsd, "limitUsd must not be null");
        this.startedBy = Objects.requireNonNull(startedBy, "startedBy must not be null");
        this.startedAt = Objects.requireNonNull(startedAt, "startedAt must not be null");
        this.reason = reason;
        this.evaluated = evaluated;
        this.status = Objects.requireNonNull(status, "status must not be null");
        if (this.repositories.isEmpty()) {
            throw new IllegalArgumentException("A canary needs a repository");
        }
        if (limitUsd.signum() <= 0) {
            throw new IllegalArgumentException("limitUsd must be above 0: " + limitUsd);
        }
    }

    /** {@code limitUsd} is the most that its runs may cost per work item, on average. {@code reason} may be null. */
    public static AgentCanary start(
            String role,
            AgentVersionNumber version,
            List<String> repositories,
            CanaryRules rules,
            BigDecimal limitUsd,
            String actor,
            String reason,
            boolean evaluated,
            Instant at) {
        var canary = new AgentCanary(
                UUID.randomUUID(), role, version, repositories, rules, limitUsd, actor, at, reason, evaluated,
                CanaryStatus.RUNNING);
        canary.publishEvent(AgentCanaryStartedEvent.of(canary.id, role, version.toString(), actor, evaluated));
        return canary;
    }

    public static AgentCanary createExisting(
            UUID id,
            String role,
            AgentVersionNumber version,
            List<String> repositories,
            CanaryRules rules,
            BigDecimal limitUsd,
            String startedBy,
            Instant startedAt,
            String reason,
            boolean evaluated,
            CanaryStatus status,
            CanaryLimit exceeded,
            CanaryFigures figures,
            String endedBy,
            Instant endedAt,
            String endReason,
            Instant readyAt) {
        var canary = new AgentCanary(
                id, role, version, repositories, rules, limitUsd, startedBy, startedAt, reason, evaluated, status);
        canary.exceeded = exceeded;
        canary.figures = figures;
        canary.endedBy = endedBy;
        canary.endedAt = endedAt;
        canary.endReason = endReason;
        canary.readyAt = readyAt;
        return canary;
    }

    /** A person released its version. */
    public void released(String actor, CanaryFigures figures, Instant at) {
        Objects.requireNonNull(actor, "actor must not be null");
        end(CanaryStatus.RELEASED, null, actor, null, figures, at);
    }

    public void withdraw(String actor, String reason, CanaryFigures figures, Instant at) {
        Objects.requireNonNull(actor, "actor must not be null");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A withdrawal needs a reason");
        }
        end(CanaryStatus.WITHDRAWN, null, actor, reason, figures, at);
    }

    /** Ends the canary if it has enough work items and a figure is above its limit. Returns whether it did. */
    public boolean judge(CanaryFigures figures, Instant at) {
        requireRunning();
        var above = above(figures);
        if (above == null) {
            return false;
        }
        end(CanaryStatus.FELL_BACK, above, null, null, figures, at);
        return true;
    }

    /** Whether it has enough work items to be judged, so that people can decide about it. */
    public boolean enough(CanaryFigures figures) {
        return figures.workItems() >= rules.minWorkItems();
    }

    /** The first limit that is exceeded, or null. In whole numbers, so that a share at its limit is never above it. */
    private CanaryLimit above(CanaryFigures figures) {
        if (!enough(figures)) {
            return null;
        }
        if (100L * figures.blockedWorkItems() > (long) rules.maxBlocked() * figures.workItems()) {
            return CanaryLimit.BLOCKED_WORK_ITEMS;
        }
        if (100L * figures.failedRuns() > (long) rules.maxFailedRuns() * figures.runs()) {
            return CanaryLimit.FAILED_RUNS;
        }
        if (figures.costUsd().compareTo(limitUsd.multiply(BigDecimal.valueOf(figures.workItems()))) > 0) {
            return CanaryLimit.AVERAGE_COST;
        }
        return null;
    }

    private void end(
            CanaryStatus outcome,
            CanaryLimit exceeded,
            String actor,
            String reason,
            CanaryFigures figures,
            Instant at) {
        requireRunning();
        this.status = outcome;
        this.exceeded = exceeded;
        this.figures = Objects.requireNonNull(figures, "figures must not be null");
        this.endedBy = actor;
        this.endedAt = Objects.requireNonNull(at, "at must not be null");
        this.endReason = reason;
        publishEvent(AgentCanaryEndedEvent.of(id, role, version.toString(), outcome, exceeded, figures, actor));
    }

    private void requireRunning() {
        if (status != CanaryStatus.RUNNING) {
            throw new IllegalStateException("The canary %s of %s@%s has ended".formatted(id, role, version));
        }
    }

    /** Whether new work of the repository gets its version. */
    public boolean covers(String repository) {
        return status == CanaryStatus.RUNNING && repositories.contains(repository);
    }

    public UUID id() {
        return id;
    }

    public String role() {
        return role;
    }

    public AgentVersionNumber version() {
        return version;
    }

    public List<String> repositories() {
        return repositories;
    }

    public CanaryRules rules() {
        return rules;
    }

    public BigDecimal limitUsd() {
        return limitUsd;
    }

    public String startedBy() {
        return startedBy;
    }

    public Instant startedAt() {
        return startedAt;
    }

    /** Null if none was given. */
    public String reason() {
        return reason;
    }

    public boolean evaluated() {
        return evaluated;
    }

    public CanaryStatus status() {
        return status;
    }

    /** Only of one that fell back. */
    public CanaryLimit exceeded() {
        return exceeded;
    }

    /** Null while it runs. */
    public CanaryFigures figures() {
        return figures;
    }

    /** Null while it runs, and if it fell back. */
    public String endedBy() {
        return endedBy;
    }

    /** Null while it runs. */
    public Instant endedAt() {
        return endedAt;
    }

    /** When it was first seen with enough work items; null before that. */
    public Instant readyAt() {
        return readyAt;
    }

    /** Only of one that was withdrawn. */
    public String endReason() {
        return endReason;
    }
}
