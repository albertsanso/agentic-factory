package dev.asf.governance.core.application.findbudget;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.governance.core.BudgetView;
import dev.asf.governance.core.domain.model.Budget;
import dev.asf.governance.core.domain.model.BudgetAmounts;
import dev.asf.governance.core.domain.port.BudgetRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import java.math.BigDecimal;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Before the first check of a work item it shows the defaults, which apply unless they change until then. */
public class FindBudgetQueryHandler extends DomainQueryHandler<FindBudgetQuery, BudgetView> {

    private final BudgetRepository budgets;
    private final RunCosts costs;
    private final WorkItemApi workItems;
    private final BudgetAmounts defaults;

    public FindBudgetQueryHandler(
            BudgetRepository budgets, RunCosts costs, WorkItemApi workItems, BudgetAmounts defaults) {
        this.budgets = budgets;
        this.costs = costs;
        this.workItems = workItems;
        this.defaults = defaults;
    }

    @Override
    public DomainQueryResponse<BudgetView> handle(FindBudgetQuery query) {
        if (workItems.find(query.workItemId()).isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        var amounts = budgets.find(query.workItemId()).map(Budget::amounts).orElse(defaults);
        var cost = costs.ofWorkItem(query.workItemId());
        return DomainQueryResponse.sucessResponse(new BudgetView(
                amounts.workItemUsd(),
                amounts.runUsd(),
                cost.costUsd(),
                cost.complete(),
                amounts.workItemUsd().subtract(cost.costUsd()).max(BigDecimal.ZERO)));
    }
}
