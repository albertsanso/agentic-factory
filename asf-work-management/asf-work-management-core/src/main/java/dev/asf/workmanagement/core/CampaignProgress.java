package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import dev.asf.workmanagement.core.domain.model.StopCause;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a campaign does next, computed from the states of its targets alone. Pure.
 *
 * <p>The pilot is over when each of its targets is done, cancelled or blocked. Then the campaign stops when the failed
 * and not excused targets exceed the limit, as a share of those that ended or are blocked: over the pilot and, as they
 * start, over all that started. It also stops once the known cost reaches its budget.
 */
public final class CampaignProgress {

    private CampaignProgress() {}

    /**
     * One repository that takes part. {@code openPullRequest} counts blocked work towards the limits.
     * {@code waiting} is null unless it could not start, and then it is left out of the choice for now.
     */
    public record Target(
            String repository,
            String project,
            boolean pilot,
            boolean excused,
            TargetState state,
            boolean openPullRequest) {

        /** Work that takes a place of a limit: started, not ended, and not blocked without a pull request. */
        public boolean open() {
            return switch (state) {
                case IN_PROGRESS, IN_REVIEW -> true;
                case BLOCKED -> openPullRequest;
                case WAITING, MERGED, NO_CHANGE, CANCELLED, LEFT_OUT -> false;
            };
        }
    }

    public static boolean pilotOver(List<Target> targets) {
        return targets.stream()
                .filter(t -> t.pilot() && t.state() != TargetState.LEFT_OUT)
                .allMatch(t -> t.state().ended() || t.state() == TargetState.BLOCKED);
    }

    public record Failures(int failed, int ended) {

        boolean exceed(int percent) {
            return failed > 0 && (long) failed * 100 > (long) percent * ended;
        }
    }

    /** Over all targets that started. Excused failures stay in the denominator. */
    public static Failures failures(List<Target> targets) {
        var counted = targets.stream()
                .filter(t -> t.state().ended() || t.state() == TargetState.BLOCKED)
                .toList();
        var failed = (int) counted.stream().filter(t -> t.state().failed() && !t.excused()).count();
        return new Failures(failed, counted.size());
    }

    /** Whether every target has ended. A campaign without one ends too. */
    public static boolean allEnded(List<Target> targets) {
        return targets.stream().allMatch(t -> t.state() == TargetState.LEFT_OUT || t.state().ended());
    }

    /** Why a running campaign must stop now, or null. */
    public static StopCause stops(List<Target> targets, CampaignLimits limits, BigDecimal costUsd, BigDecimal budgetUsd) {
        if (pilotOver(targets) && failures(targets).exceed(limits.maxFailedPercent())) {
            return StopCause.FAILURES;
        }
        return budgetUsd != null && costUsd.compareTo(budgetUsd) >= 0 ? StopCause.BUDGET : null;
    }

    /**
     * The targets to start now, those of the pilot first and the others only once it is over, each group by name, as
     * far as the limits leave room. {@code openElsewhere} is the open work of other campaigns by project, and
     * {@code cannotStart} the repositories that cannot be started at the moment and take no place of a limit.
     */
    public static List<Target> startable(
            List<Target> targets, CampaignLimits limits, Map<String, Integer> openElsewhere, Set<String> cannotStart) {
        var pilotOver = pilotOver(targets);
        var open = (int) targets.stream().filter(Target::open).count();
        var byProject = new HashMap<>(openElsewhere);
        targets.stream().filter(Target::open).forEach(t -> byProject.merge(t.project(), 1, Integer::sum));
        var waiting = targets.stream()
                .filter(t -> t.state() == TargetState.WAITING && (t.pilot() || pilotOver))
                .filter(t -> !cannotStart.contains(t.repository()))
                .sorted(Comparator.comparing((Target t) -> !t.pilot()).thenComparing(Target::repository))
                .toList();
        var start = new ArrayList<Target>();
        for (var target : waiting) {
            if (open >= limits.maxOpen()) {
                break;
            }
            if (byProject.getOrDefault(target.project(), 0) >= limits.maxOpenPerProject()) {
                continue;
            }
            start.add(target);
            open++;
            byProject.merge(target.project(), 1, Integer::sum);
        }
        return start;
    }
}
