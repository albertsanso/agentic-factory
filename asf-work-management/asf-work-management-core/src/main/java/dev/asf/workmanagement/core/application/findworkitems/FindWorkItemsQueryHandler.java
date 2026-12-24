package dev.asf.workmanagement.core.application.findworkitems;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.governance.api.RiskTiers;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.PageStart;
import dev.asf.workmanagement.core.WorkItemPage;
import dev.asf.workmanagement.core.WorkItemSummary;
import dev.asf.workmanagement.core.domain.port.WorkItemList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Three lookups per page besides that of the access, whatever its size: the work items, their tiers and their costs. */
public class FindWorkItemsQueryHandler extends DomainQueryHandler<FindWorkItemsQuery, WorkItemPage> {

    private final WorkItemList workItems;
    private final RiskTiers risks;
    private final RunCosts costs;
    private final Projects projects;

    public FindWorkItemsQueryHandler(WorkItemList workItems, RiskTiers risks, RunCosts costs, Projects projects) {
        this.workItems = workItems;
        this.risks = risks;
        this.costs = costs;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<WorkItemPage> handle(FindWorkItemsQuery query) {
        var access = projects.accessOf(query.user());
        if (query.project() != null && !access.allows(query.project())) {
            // As for a project that does not exist.
            return DomainQueryResponse.sucessResponse(new WorkItemPage(List.of(), null));
        }
        // Filtered where the rows are read, so that a page is as full as if there were no other projects.
        var visible = query.project() != null
                ? Optional.of(Set.of(query.project()))
                : access.every() ? Optional.<Set<String>>empty() : Optional.of(access.keys());
        // One more than asked for says whether there is a next page.
        var found = workItems.find(
                visible, query.repository(), query.stage(), query.statuses(), query.before(), query.limit() + 1);
        var more = found.size() > query.limit();
        var shown = more ? found.subList(0, query.limit()) : found;
        var ids = shown.stream().map(WorkItemSummary::id).toList();
        var tiers = risks.of(ids);
        var spent = costs.ofWorkItems(ids);
        var items = shown.stream()
                .map(workItem -> {
                    var cost = spent.get(workItem.id());
                    return new WorkItemPage.Entry(
                            workItem,
                            tiers.get(workItem.id()),
                            cost == null ? null : new WorkItemPage.Cost(cost.costUsd(), cost.complete()));
                })
                .toList();
        var last = shown.isEmpty() ? null : shown.getLast();
        return DomainQueryResponse.sucessResponse(
                new WorkItemPage(items, more ? new PageStart(last.receivedAt(), last.id()) : null));
    }
}
