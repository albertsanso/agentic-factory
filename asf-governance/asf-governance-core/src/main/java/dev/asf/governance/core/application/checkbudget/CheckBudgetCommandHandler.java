package dev.asf.governance.core.application.checkbudget;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.governance.core.BudgetStatus;
import dev.asf.governance.core.ProjectBudgets;
import dev.asf.governance.core.domain.model.Budget;
import dev.asf.governance.core.domain.port.BudgetRepository;
import java.util.concurrent.atomic.AtomicReference;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CheckBudgetCommandHandler extends DomainCommandHandler<CheckBudgetCommand> {

    private final BudgetRepository budgets;
    private final RunCosts costs;
    private final ProjectBudgets initial;

    public CheckBudgetCommandHandler(BudgetRepository budgets, RunCosts costs, ProjectBudgets initial) {
        this.budgets = budgets;
        this.costs = costs;
        this.initial = initial;
    }

    @Override
    public DomainCommandResponse handle(CheckBudgetCommand command) {
        var cost = costs.ofRun(command.runId());
        if (cost.isEmpty()) {
            return DomainCommandResponse.failResponse("Unknown run " + command.runId());
        }
        var workItemId = cost.get().workItemId();
        var runCost = cost.get().run().costUsd();
        var workItemCost = cost.get().workItem().costUsd();
        // A budget that a person set, or that an earlier check stored, stays whatever the project says now.
        if (budgets.find(workItemId).isEmpty()) {
            budgets.insertIfAbsent(Budget.createNew(workItemId, initial.of(cost.get(), costs, budgets)));
        }
        var status = new AtomicReference<BudgetStatus>();
        budgets.update(workItemId, budget -> {
            budget.check(command.runId(), runCost, workItemCost);
            status.set(new BudgetStatus(
                    budget.amounts().runUsd(), runCost, budget.amounts().workItemUsd(), workItemCost));
        });
        return DomainCommandResponse.successResponse(status.get());
    }
}
