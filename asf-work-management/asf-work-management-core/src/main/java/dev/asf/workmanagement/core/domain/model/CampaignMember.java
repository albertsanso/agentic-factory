package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;

/**
 * One configured repository of a campaign: what the search found, and whether it is a target. {@code delivers} says
 * whether it opens pull requests, as only such a one can be chosen. {@code byHand} is a target that the search did not
 * find, {@code excused} one whose failure a person has accepted by resuming. {@code waitingReason} says why a target
 * could not be started when it was due. The state of its work is that of the work item and is not kept here.
 */
public record CampaignMember(
        String name,
        boolean delivers,
        RepositorySearchState search,
        boolean chosen,
        boolean pilot,
        boolean byHand,
        boolean leftOut,
        boolean excused,
        WorkItemId workItem,
        String waitingReason) {

    public static CampaignMember of(String name, boolean delivers) {
        return new CampaignMember(
                name,
                delivers,
                delivers
                        ? RepositorySearchState.waiting()
                        : RepositorySearchState.unknown("It does not deliver pull requests"),
                false,
                false,
                false,
                false,
                false,
                null,
                null);
    }

    /** Chosen and not left out. */
    public boolean target() {
        return chosen && !leftOut;
    }

    public CampaignMember searched(RepositorySearchState state) {
        return new CampaignMember(
                name, delivers, state, chosen, pilot, byHand, leftOut, excused, workItem, waitingReason);
    }

    public CampaignMember choose(boolean chosen, boolean pilot) {
        return new CampaignMember(
                name,
                delivers,
                search,
                chosen,
                chosen && pilot,
                chosen && search.state() != SearchState.FOUND,
                false,
                false,
                workItem,
                null);
    }

    public CampaignMember leave() {
        return new CampaignMember(
                name, delivers, search, chosen, pilot, byHand, true, excused, workItem, null);
    }

    public CampaignMember excuse(boolean excused) {
        return new CampaignMember(
                name, delivers, search, chosen, pilot, byHand, leftOut, excused, workItem, waitingReason);
    }

    public CampaignMember started(WorkItemId workItem) {
        return new CampaignMember(
                name, delivers, search, chosen, pilot, byHand, leftOut, excused, workItem, null);
    }

    public CampaignMember waiting(String reason) {
        return new CampaignMember(
                name, delivers, search, chosen, pilot, byHand, leftOut, excused, workItem, reason);
    }
}
