package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.RoleWork;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkOutcomes.Acceptance;
import dev.asf.workmanagement.api.WorkOutcomes.State;
import dev.asf.workmanagement.api.WorkOutcomes.WorkOutcome;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the work of a canary came to, next to that of the version it would replace. Pure: what counts is decided here.
 * It names no winner: with {@code tooFew}, either side has fewer than {@code minWorkItems} work items that count, and
 * with more, small differences can still be chance.
 *
 * <p>A work item counts if it has a counted run of the role and has ended: it is done, or people closed its pull request.
 * Open work would lower the figures of a young canary alone. What was cancelled otherwise says nothing.
 */
public record CanaryComparison(
        UUID canaryId,
        String role,
        int minWorkItems,
        boolean tooFew,
        Side canary,
        Side baseline,
        Difference difference) {

    /**
     * {@code workItems} count, and {@code open} and {@code cancelled} ones do not. {@code version} is null if the role
     * had no release then. {@code missing} is {@code NO_WORK} if the version did no work in that time in these
     * repositories, and null otherwise.
     */
    public record Side(
            String version,
            Instant from,
            Instant until,
            String missing,
            int workItems,
            int open,
            int cancelled,
            Accepted accepted,
            BigDecimal reworkRounds,
            Cost cost,
            RunTime runTime) {}

    /**
     * Of the pull requests that people merged or closed: {@code share}, from 0 to 1 and null without any, is that of
     * {@code accepted} in {@code count}. {@code unknown} were left out, and so were {@code notReviewed}, which the factory
     * merged and nobody reviewed.
     */
    public record Accepted(int count, int accepted, int unknown, int notReviewed, BigDecimal share) {}

    /** Per work item: null without any, and a lower bound unless {@code complete}. */
    public record Cost(BigDecimal averageUsd, boolean complete) {}

    /**
     * Per work item, of those {@code workItems} whose runs all have a time; null without any. {@code untimedRuns} have
     * none, as they ended before run times were kept.
     */
    public record RunTime(Long averageSeconds, int workItems, int untimedRuns) {}

    /** The canary minus the baseline; null where one of the two has no value, or a cost is a lower bound. */
    public record Difference(BigDecimal acceptedShare, BigDecimal reworkRounds, BigDecimal costUsd, Long runSeconds) {}

    private static final int SHARE_DIGITS = 4;
    private static final int ROUND_DIGITS = 2;
    private static final int COST_DIGITS = 6;

    /** How long before the canary the work of the baseline may have started. */
    public static final Duration BEFORE = Duration.ofDays(90);

    /**
     * @param replaced the version that was released when the canary started, or null
     * @param outcomes of all the work items on both sides
     * @param now the end of the period of a canary that still runs
     */
    public static CanaryComparison of(
            AgentCanary canary,
            AgentVersionNumber replaced,
            List<RoleWork> work,
            List<RoleWork> before,
            Map<WorkItemId, WorkOutcome> outcomes,
            Instant now) {
        var minimum = canary.rules().minWorkItems();
        var tried = side(
                canary.version().toString(), canary.startedAt(), canary.endedAt() == null ? now : canary.endedAt(), work,
                outcomes);
        var baseline = side(
                replaced == null ? null : replaced.toString(), canary.startedAt().minus(BEFORE), canary.startedAt(),
                before, outcomes);
        return new CanaryComparison(
                canary.id(),
                canary.role(),
                minimum,
                tried.workItems() < minimum || baseline.workItems() < minimum,
                tried,
                baseline,
                difference(tried, baseline));
    }

    private static Side side(
            String version, Instant from, Instant until, List<RoleWork> work, Map<WorkItemId, WorkOutcome> outcomes) {
        var counted = work.stream()
                .filter(one -> one.runs() > 0)
                .filter(one -> state(one, outcomes) == State.DONE || state(one, outcomes) == State.CLOSED)
                .toList();
        return new Side(
                version,
                from,
                until,
                work.isEmpty() ? "NO_WORK" : null,
                counted.size(),
                count(work, outcomes, State.OPEN),
                count(work, outcomes, State.CANCELLED),
                accepted(counted, outcomes),
                average(
                        BigDecimal.valueOf(counted.stream()
                                .mapToLong(one -> outcomes.get(one.workItemId()).reworkRounds())
                                .sum()),
                        counted.size(),
                        ROUND_DIGITS),
                new Cost(
                        average(
                                counted.stream().map(RoleWork::costUsd).reduce(BigDecimal.ZERO, BigDecimal::add),
                                counted.size(),
                                COST_DIGITS),
                        counted.stream().allMatch(RoleWork::costComplete)),
                runTime(counted));
    }

    private static State state(RoleWork work, Map<WorkItemId, WorkOutcome> outcomes) {
        return outcomes.get(work.workItemId()).state();
    }

    private static int count(List<RoleWork> work, Map<WorkItemId, WorkOutcome> outcomes, State state) {
        return (int) work.stream().filter(one -> state(one, outcomes) == state).count();
    }

    private static Accepted accepted(List<RoleWork> counted, Map<WorkItemId, WorkOutcome> outcomes) {
        var accepted = count(counted, outcomes, Acceptance.ACCEPTED);
        var count = accepted + count(counted, outcomes, Acceptance.CHANGED);
        return new Accepted(
                count,
                accepted,
                count(counted, outcomes, Acceptance.UNKNOWN),
                count(counted, outcomes, Acceptance.NOT_REVIEWED),
                average(BigDecimal.valueOf(accepted), count, SHARE_DIGITS));
    }

    private static int count(List<RoleWork> counted, Map<WorkItemId, WorkOutcome> outcomes, Acceptance acceptance) {
        return (int) counted.stream()
                .filter(one -> outcomes.get(one.workItemId()).acceptance() == acceptance)
                .count();
    }

    /** A work item of which one run has no time would look faster than it was, so it is left out as a whole. */
    private static RunTime runTime(List<RoleWork> counted) {
        var timed = counted.stream().filter(one -> one.untimedRuns() == 0).toList();
        var total = timed.stream().map(RoleWork::runTime).reduce(Duration.ZERO, Duration::plus);
        return new RunTime(
                timed.isEmpty() ? null : total.dividedBy(timed.size()).toSeconds(),
                timed.size(),
                counted.stream().mapToInt(RoleWork::untimedRuns).sum());
    }

    private static BigDecimal average(BigDecimal sum, int count, int digits) {
        return count == 0 ? null : sum.divide(BigDecimal.valueOf(count), digits, RoundingMode.HALF_UP);
    }

    private static Difference difference(Side canary, Side baseline) {
        var seconds = canary.runTime().averageSeconds();
        var secondsBefore = baseline.runTime().averageSeconds();
        return new Difference(
                minus(canary.accepted().share(), baseline.accepted().share()),
                minus(canary.reworkRounds(), baseline.reworkRounds()),
                canary.cost().complete() && baseline.cost().complete()
                        ? minus(canary.cost().averageUsd(), baseline.cost().averageUsd())
                        : null,
                seconds == null || secondsBefore == null ? null : seconds - secondsBefore);
    }

    private static BigDecimal minus(BigDecimal value, BigDecimal other) {
        return value == null || other == null ? null : value.subtract(other);
    }
}
