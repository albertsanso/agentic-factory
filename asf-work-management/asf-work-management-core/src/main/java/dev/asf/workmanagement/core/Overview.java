package dev.asf.workmanagement.core;

import java.time.Instant;
import java.util.List;

/** The open work of the projects that somebody may see, and what they can act on. */
public record Overview(
        StageCounts stages,
        Blocked blocked,
        List<ActiveIteration> iterations,
        List<CampaignSummary> campaigns,
        List<WaitingReview> reviews,
        AutomaticStop stop) {

    /** A change that was merged without a person and that the caller can review, waiting {@code since} then. */
    public record WaitingReview(ChangeWork work, Instant since) {}

    /** All automatic merging was stopped by {@code actor}; null while it runs and for those who see only some projects. */
    public record AutomaticStop(String actor, Instant since) {}

    /** Those that the caller can answer or retry: how many there are, and those that wait the longest. */
    public record Blocked(int count, List<Waiting> longest) {}

    /**
     * {@code since} is when it was blocked the last time. If that is not known, {@code exact} is false and it is when
     * its intent arrived.
     */
    public record Waiting(BlockedWork work, Instant since, boolean exact) {}

    /** {@code finished} of its {@code committed} requirements are delivered, by the rule of its report. */
    public record ActiveIteration(
            String project, int number, String goal, Instant endsAt, int committed, int finished) {}
}
