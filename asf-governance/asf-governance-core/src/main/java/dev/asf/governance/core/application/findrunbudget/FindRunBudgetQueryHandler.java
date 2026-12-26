package dev.asf.governance.core.application.findrunbudget;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.governance.core.ProjectBudgets;
import dev.asf.governance.core.RunBudgetView;
import dev.asf.governance.core.domain.model.Budget;
import dev.asf.governance.core.domain.port.BudgetRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/**
 * The budget of each run of the work item that the run belongs to. Before its first check it shows what applies if
 * nothing changes until then; a run without a work item has the default.
 */
public class FindRunBudgetQueryHandler extends DomainQueryHandler<FindRunBudgetQuery, RunBudgetView> {

    private final BudgetRepository budgets;
    private final RunCosts costs;
    private final ProjectBudgets initial;

    public FindRunBudgetQueryHandler(BudgetRepository budgets, RunCosts costs, ProjectBudgets initial) {
        this.budgets = budgets;
        this.costs = costs;
        this.initial = initial;
    }

    @Override
    public DomainQueryResponse<RunBudgetView> handle(FindRunBudgetQuery query) {
        var cost = costs.ofRun(query.runId());
        if (cost.isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        var workItemId = cost.get().workItemId();
        var amounts = budgets.find(workItemId)
                .map(Budget::amounts)
                .orElseGet(() -> initial.of(cost.get(), costs, budgets));
        return DomainQueryResponse.sucessResponse(new RunBudgetView(
                amounts.runUsd(), cost.get().run().costUsd(), cost.get().run().complete()));
    }
}
