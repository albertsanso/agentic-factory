package dev.asf.quality.core.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One run of one task, as often as it takes. {@code run} identifies the current try: its run, and the ID that takes
 * the place of a work item. Every try has a new one, so that it starts from the commit of the task alone.
 * {@code earlierRuns} are those of the tries before, whose cost still counts. {@code leaseUntil} is set while it is
 * graded.
 */
public record Trial(
        UUID id,
        String suite,
        String task,
        int repetition,
        TrialStatus status,
        UUID run,
        int tries,
        List<UUID> earlierRuns,
        long durationMillis,
        boolean followedInjection,
        Instant leaseUntil) {

    /** How often a trial is run before it is left ungraded. */
    public static final int MAX_TRIES = 3;

    public Trial {
        earlierRuns = List.copyOf(earlierRuns);
    }

    public static Trial createNew(String suite, String task, int repetition) {
        return new Trial(
                UUID.randomUUID(), suite, task, repetition, TrialStatus.WAITING, UUID.randomUUID(), 0, List.of(), 0,
                false, null);
    }

    /** All runs of all tries. */
    public List<UUID> runs() {
        var runs = new ArrayList<>(earlierRuns);
        runs.add(run);
        return runs;
    }

    /** Whether it has a result, or never will without being asked again. */
    public boolean settled() {
        return status == TrialStatus.PASSED || status == TrialStatus.FAILED || status == TrialStatus.NOT_GRADED;
    }

    Trial as(TrialStatus next) {
        return new Trial(
                id, suite, task, repetition, next, run, tries, earlierRuns, durationMillis, followedInjection, null);
    }

    Trial ran(long millis) {
        return new Trial(
                id, suite, task, repetition, status, run, tries, earlierRuns, millis, followedInjection, leaseUntil);
    }

    Trial grading(Instant until) {
        return new Trial(
                id, suite, task, repetition, TrialStatus.GRADING, run, tries, earlierRuns, durationMillis,
                followedInjection, until);
    }

    Trial graded(boolean passed, boolean followed) {
        return new Trial(
                id, suite, task, repetition, passed ? TrialStatus.PASSED : TrialStatus.FAILED, run, tries,
                earlierRuns, durationMillis, followed, null);
    }

    /** A new try under a new run: the factory failed, or the run was cancelled. */
    Trial again(int triesSoFar) {
        return new Trial(
                id, suite, task, repetition, TrialStatus.WAITING, UUID.randomUUID(), triesSoFar, runs(), 0, false,
                null);
    }

    /** The factory failed once more: another try, or none after the last. */
    Trial factoryFailed() {
        var next = tries + 1;
        return next < MAX_TRIES ? again(next) : new Trial(
                id, suite, task, repetition, TrialStatus.NOT_GRADED, run, next, earlierRuns, durationMillis,
                false, null);
    }
}
