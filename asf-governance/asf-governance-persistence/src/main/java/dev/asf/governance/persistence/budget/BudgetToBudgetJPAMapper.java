package dev.asf.governance.persistence.budget;

import dev.asf.governance.core.domain.model.Budget;
import dev.asf.platform.kernel.RunId;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
class BudgetToBudgetJPAMapper implements Function<Budget, BudgetJPA> {

    @Override
    public BudgetJPA apply(Budget budget) {
        var row = new BudgetJPA();
        row.workItemId = budget.workItemId().value();
        row.workItemBudgetUsd = budget.amounts().workItemUsd();
        row.runBudgetUsd = budget.amounts().runUsd();
        row.exceededRunIds =
                budget.exceededRuns().stream().map(RunId::value).toArray(UUID[]::new);
        return row;
    }
}
