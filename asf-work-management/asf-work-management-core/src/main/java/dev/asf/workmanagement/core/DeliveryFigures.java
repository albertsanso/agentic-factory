package dev.asf.workmanagement.core;

import dev.asf.governance.api.MergeReview;
import dev.asf.workmanagement.core.IterationReport.Cost;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * The key figures of a period, compared with the period before. Pure: what counts is decided here alone, for a figure
 * and for the list behind it, so that the two cannot differ.
 *
 * <p>Lead time counts all work that was done. Acceptance counts the pull requests that people merged or closed, without
 * those of which it is not known. Cost counts merged pull requests; what was cancelled is next to it in
 * {@code cameToNothing}.
 */
public record DeliveryFigures(
        LeadTime leadTime, Acceptance acceptance, MergedCost cost, LeadTime timeToProduction) {

    /** Whether a change is good, by the direction of the figure. */
    public enum Verdict {
        BETTER,
        WORSE,
        EQUAL
    }

    /** Why there is no verdict. */
    public enum NoVerdict {
        /** Nothing in the period itself. */
        NO_DATA,
        NO_PREVIOUS_DATA,
        /** A model call of one of the two had no known price. */
        LOWER_BOUND
    }

    /**
     * {@code previous} is the value of the period before, null if it has none. Of {@code verdict} and {@code reason}
     * exactly one is null.
     */
    public record Change<T>(T previous, Verdict verdict, NoVerdict reason) {}

    /** {@code median} is null if {@code count} is 0. */
    public record LeadTime(int count, Duration median, Change<Duration> change) {}

    /**
     * {@code share} is that of {@code accepted} in {@code count}, from 0 to 1, and null if there is none.
     * {@code unknown} is how many merged pull requests were left out, and {@code notReviewed} how many that the factory
     * merged were left out because nobody reviewed them.
     */
    public record Acceptance(
            int count, int accepted, int unknown, int notReviewed, BigDecimal share, Change<BigDecimal> change) {}

    /** {@code average} is null if {@code count} is 0, and a lower bound unless {@code complete}. */
    public record MergedCost(
            int count, BigDecimal average, boolean complete, CameToNothing cameToNothing, Change<BigDecimal> change) {}

    /** The work that was cancelled, also by closing its pull request. */
    public record CameToNothing(int count, Cost cost) {}

    /** Why a pull request does not count as accepted without changes. */
    public enum Reason {
        /** A person asked for changes at a gate about the change. */
        GATE,
        /** A review of the pull request asked for changes. */
        REVIEW,
        /** People committed to the branch. */
        COMMITS,
        /** People closed it without merging it. */
        CLOSED,
        /** The review of what the factory merged found a defect. */
        SAMPLE_DEFECT
    }

    /**
     * What one work item adds to a figure. {@code accepted} is null for the other figures, and so is what has no value
     * for this work item.
     */
    public record Contribution(EndedChange change, Boolean accepted, List<Reason> reasons) {}

    /** What people thought of the change of one work item. */
    public enum Judgement {
        ACCEPTED,
        CHANGED,
        /** Merged, and nothing speaks against it but that something is not known. */
        UNKNOWN,
        /** The factory merged it, nothing speaks against it, and nobody has reviewed it. */
        NOT_REVIEWED,
        /** People neither merged nor closed a pull request of it. */
        NOT_DECIDED
    }

    /** As {@link #acceptance} counts it. */
    public static Judgement judgement(EndedChange change) {
        if (!decided(change)) {
            return Judgement.NOT_DECIDED;
        }
        var accepted = accepted(change);
        if (accepted != null) {
            return accepted ? Judgement.ACCEPTED : Judgement.CHANGED;
        }
        return change.pullRequest().review() == null ? Judgement.UNKNOWN : Judgement.NOT_REVIEWED;
    }

    private static final int SHARE_DIGITS = 4;
    private static final int COST_DIGITS = 6;

    /** Without deployments: the time to production is then not available. */
    public static DeliveryFigures of(List<EndedChange> period, List<EndedChange> before) {
        return of(period, before, List.of(), List.of());
    }

    /**
     * {@code produced} are the work items that first reached production in the period, each ending then, and
     * {@code producedBefore} those of the period before.
     */
    public static DeliveryFigures of(
            List<EndedChange> period, List<EndedChange> before, List<EndedChange> produced,
            List<EndedChange> producedBefore) {
        return new DeliveryFigures(
                leadTime(period, before), acceptance(period, before), cost(period, before),
                leadTime(produced, producedBefore));
    }

    /** Exactly the work items that the figure counts, the last to end first. */
    public static List<Contribution> behind(DeliveryFigure figure, List<EndedChange> period) {
        return counted(figure, period).stream()
                .sorted(Comparator.comparing(EndedChange::endedAt)
                        .reversed()
                        .thenComparing(change -> change.work().id().value()))
                .map(change -> figure == DeliveryFigure.ACCEPTANCE
                        ? new Contribution(change, accepted(change), reasons(change))
                        : new Contribution(change, null, List.of()))
                .toList();
    }

    private static List<EndedChange> counted(DeliveryFigure figure, List<EndedChange> period) {
        Predicate<EndedChange> counts =
                switch (figure) {
                    case LEAD_TIME, TIME_TO_PRODUCTION -> EndedChange::done;
                    case ACCEPTANCE -> change -> decided(change) && accepted(change) != null;
                    case COST -> EndedChange::merged;
                };
        return period.stream().filter(counts).toList();
    }

    /** Whether people merged or closed its pull request. */
    private static boolean decided(EndedChange change) {
        return change.merged() || change.closed();
    }

    /**
     * One reason is enough, also if something else is not known. Null if nothing speaks against it but that. What the
     * factory merged is accepted by its review alone.
     */
    private static Boolean accepted(EndedChange change) {
        if (!reasons(change).isEmpty()) {
            return false;
        }
        var review = change.pullRequest().review();
        if (review != null) {
            return review == MergeReview.PASSED ? true : null;
        }
        return change.pullRequest().peopleCommitted() == null ? null : true;
    }

    private static List<Reason> reasons(EndedChange change) {
        var reasons = new ArrayList<Reason>();
        if (change.closed()) {
            reasons.add(Reason.CLOSED);
        }
        if (change.returnedAtGate()) {
            reasons.add(Reason.GATE);
        }
        if (change.pullRequest().returnedByReview()) {
            reasons.add(Reason.REVIEW);
        }
        if (Boolean.TRUE.equals(change.pullRequest().peopleCommitted())) {
            reasons.add(Reason.COMMITS);
        }
        if (change.pullRequest().review() == MergeReview.DEFECT) {
            reasons.add(Reason.SAMPLE_DEFECT);
        }
        return List.copyOf(reasons);
    }

    // ---- lead time

    private static LeadTime leadTime(List<EndedChange> period, List<EndedChange> before) {
        var median = median(period);
        return new LeadTime(
                counted(DeliveryFigure.LEAD_TIME, period).size(), median, change(median, median(before), false, true));
    }

    /** One work item that waited over a holiday would move an average by days. In whole seconds, as it is shown. */
    private static Duration median(List<EndedChange> changes) {
        var times = counted(DeliveryFigure.LEAD_TIME, changes).stream()
                .map(EndedChange::leadTime)
                .sorted()
                .toList();
        if (times.isEmpty()) {
            return null;
        }
        var upper = times.get(times.size() / 2);
        var median = times.size() % 2 == 1 ? upper : upper.plus(times.get(times.size() / 2 - 1)).dividedBy(2);
        return Duration.ofSeconds(median.toSeconds());
    }

    // ---- acceptance

    private static Acceptance acceptance(List<EndedChange> period, List<EndedChange> before) {
        var counted = counted(DeliveryFigure.ACCEPTANCE, period);
        var share = share(counted);
        var leftOut = period.stream()
                .filter(change -> decided(change) && accepted(change) == null)
                .toList();
        var notReviewed = (int) leftOut.stream()
                .filter(change -> change.pullRequest().review() != null)
                .count();
        return new Acceptance(
                counted.size(),
                accepted(counted),
                leftOut.size() - notReviewed,
                notReviewed,
                share,
                change(share, share(counted(DeliveryFigure.ACCEPTANCE, before)), false, false));
    }

    private static int accepted(List<EndedChange> counted) {
        return (int) counted.stream().filter(change -> Boolean.TRUE.equals(accepted(change))).count();
    }

    private static BigDecimal share(List<EndedChange> counted) {
        return counted.isEmpty()
                ? null
                : BigDecimal.valueOf(accepted(counted))
                        .divide(BigDecimal.valueOf(counted.size()), SHARE_DIGITS, RoundingMode.HALF_UP);
    }

    // ---- cost

    private static MergedCost cost(List<EndedChange> period, List<EndedChange> before) {
        var merged = counted(DeliveryFigure.COST, period);
        var mergedBefore = counted(DeliveryFigure.COST, before);
        var spent = spent(merged);
        var average = average(merged);
        var cancelled = period.stream().filter(change -> !change.done()).toList();
        return new MergedCost(
                merged.size(),
                average,
                spent.complete(),
                new CameToNothing(cancelled.size(), spent(cancelled)),
                change(
                        average,
                        average(mergedBefore),
                        !spent.complete() || !spent(mergedBefore).complete(),
                        true));
    }

    /** An average, so that times the count it is what was spent. */
    private static BigDecimal average(List<EndedChange> merged) {
        return merged.isEmpty()
                ? null
                : spent(merged).usd().divide(BigDecimal.valueOf(merged.size()), COST_DIGITS, RoundingMode.HALF_UP);
    }

    private static Cost spent(List<EndedChange> changes) {
        return changes.stream().map(EndedChange::cost).reduce(Cost.NONE, Cost::plus);
    }

    // ---- comparison

    private static <T extends Comparable<? super T>> Change<T> change(
            T now, T previous, boolean lowerBound, boolean lessIsBetter) {
        if (now == null) {
            return new Change<>(previous, null, NoVerdict.NO_DATA);
        }
        if (previous == null) {
            return new Change<>(null, null, NoVerdict.NO_PREVIOUS_DATA);
        }
        if (lowerBound) {
            return new Change<>(previous, null, NoVerdict.LOWER_BOUND);
        }
        var difference = now.compareTo(previous);
        var verdict = difference == 0
                ? Verdict.EQUAL
                : difference < 0 == lessIsBetter ? Verdict.BETTER : Verdict.WORSE;
        return new Change<>(previous, verdict, null);
    }
}
