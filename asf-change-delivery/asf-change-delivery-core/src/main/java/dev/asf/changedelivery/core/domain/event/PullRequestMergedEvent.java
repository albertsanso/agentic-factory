package dev.asf.changedelivery.core.domain.event;

import dev.asf.changedelivery.core.domain.model.MergeState;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The pull request was merged, by people or, if {@code automatic}, by the factory. */
public class PullRequestMergedEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final String mergeCommit;
    private final String mergedBy;
    private final boolean automatic;
    private final MergeState.Grounds grounds;

    private PullRequestMergedEvent(
            WorkItemId workItemId,
            String mergeCommit,
            String mergedBy,
            boolean automatic,
            MergeState.Grounds grounds) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.mergeCommit = mergeCommit;
        this.mergedBy = mergedBy;
        this.automatic = automatic;
        this.grounds = grounds;
    }

    public static PullRequestMergedEvent of(
            WorkItemId workItemId,
            String mergeCommit,
            String mergedBy,
            boolean automatic,
            MergeState.Grounds grounds) {
        return new PullRequestMergedEvent(workItemId, mergeCommit, mergedBy, automatic, grounds);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String mergeCommit() {
        return mergeCommit;
    }

    /** The login of the account that merged, or null if the platform named none. */
    public String mergedBy() {
        return mergedBy;
    }

    public boolean automatic() {
        return automatic;
    }

    /** Null unless the factory merged. */
    public MergeState.Grounds grounds() {
        return grounds;
    }
}
