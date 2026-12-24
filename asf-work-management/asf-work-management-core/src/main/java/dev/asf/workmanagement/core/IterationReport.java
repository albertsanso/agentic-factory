package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * What an iteration delivered and what it cost. Stored as it was when the iteration was closed, so a new field must
 * be readable where it is missing.
 */
public record IterationReport(
        List<Delivered> delivered,
        List<Open> open,
        int criteria,
        int covered,
        List<Finding> findings,
        Cost estimated,
        Cost actual,
        Cost planning,
        Review review,
        List<Work> work,
        List<Unplanned> unplanned) {

    /** Says of these work items that closing the iteration ended them. */
    IterationReport withCancelled(Set<WorkItemId> cancelled) {
        return new IterationReport(
                delivered, open, criteria, covered, findings, estimated, actual, planning, review,
                work.stream()
                        .map(one -> !cancelled.contains(one.id())
                                ? one
                                : new Work(
                                        one.id(), one.title(), one.requirement(), WorkItemStatus.CANCELLED,
                                        one.carriedOver(), one.cost()))
                        .toList(),
                unplanned);
    }

    public enum Decision {
        CARRY_OVER,
        RETURN
    }

    public record Delivered(int requirement, int version, String title) {}

    /**
     * {@code criteria} are those that nothing covers, and {@code live} the work items that are not over, which returning
     * it cancels. {@code decision} is null until somebody closes the iteration.
     */
    public record Open(
            int requirement, int version, String title, List<String> criteria, List<LiveWork> live, Decision decision) {}

    /** {@code pullRequestUrl} is null if none is open. */
    public record LiveWork(WorkItemId id, String title, WorkItemStatus status, String pullRequestUrl) {}

    /** One that nobody accepted. {@code source} is the role of the agent that reported it, or null for a check. */
    public record Finding(WorkItemId workItem, String source, String severity, String path, String problem) {}

    /** {@code complete} is false if a model had no price: then it is a lower bound. */
    public record Cost(BigDecimal usd, boolean complete) {

        static final Cost NONE = new Cost(BigDecimal.ZERO, true);

        Cost plus(Cost other) {
            return new Cost(usd.add(other.usd()), complete && other.complete());
        }
    }

    /**
     * {@code estimatedHours} is what the plan expected. {@code waitedMinutes} is how long the approvals waited for the
     * {@code decisions} of people, which says nothing about how long somebody read.
     */
    public record Review(BigDecimal estimatedHours, int decisions, long waitedMinutes) {}

    /** What a work item cost from when it joined the iteration. {@code carriedOver} says that another one started it. */
    public record Work(
            WorkItemId id, String title, int requirement, WorkItemStatus status, boolean carriedOver, Cost cost) {}

    /** Work that was submitted during the iteration and belongs to no requirement. */
    public record Unplanned(
            WorkItemId id, String title, String requester, String urgentReason, WorkItemStatus status, Cost cost) {}
}
