package dev.asf.workmanagement.core.application.findworkitembrief;

import dev.asf.workmanagement.core.WorkItemBrief;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.CampaignBriefs;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkItemBriefQueryHandler extends DomainQueryHandler<FindWorkItemBriefQuery, WorkItemBrief> {

    private final WorkItemRepository workItems;
    private final CampaignBriefs briefs;

    public FindWorkItemBriefQueryHandler(WorkItemRepository workItems, CampaignBriefs briefs) {
        this.workItems = workItems;
        this.briefs = briefs;
    }

    @Override
    public DomainQueryResponse<WorkItemBrief> handle(FindWorkItemBriefQuery query) {
        var link = workItems.find(query.workItemId()).map(WorkItem::campaign);
        return link.flatMap(found -> briefs.findApproved(found.campaign()).map(brief -> new WorkItemBrief(found, brief)))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
