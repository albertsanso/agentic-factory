package dev.asf.governance.core.application.setbudget;

import dev.asf.governance.core.BudgetRejection;
import dev.asf.governance.core.domain.model.Budget;
import dev.asf.governance.core.domain.model.BudgetAmounts;
import dev.asf.governance.core.domain.port.BudgetRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SetBudgetCommandHandler extends DomainCommandHandler<SetBudgetCommand> {

    private final BudgetRepository budgets;
    private final WorkItemApi workItems;

    public SetBudgetCommandHandler(BudgetRepository budgets, WorkItemApi workItems) {
        this.budgets = budgets;
        this.workItems = workItems;
    }

    @Override
    public DomainCommandResponse handle(SetBudgetCommand command) {
        BudgetAmounts amounts;
        try {
            amounts = new BudgetAmounts(command.workItemBudgetUsd(), command.runBudgetUsd());
        } catch (IllegalArgumentException e) {
            return DomainCommandResponse.failResponse(new BudgetRejection.InvalidAmount(e.getMessage()));
        }
        if (workItems.find(command.workItemId()).isEmpty()) {
            return DomainCommandResponse.failResponse(new BudgetRejection.UnknownWorkItem());
        }
        budgets.insertIfAbsent(Budget.createNew(command.workItemId(), amounts));
        budgets.update(command.workItemId(), budget -> budget.change(amounts, command.actor()));
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
