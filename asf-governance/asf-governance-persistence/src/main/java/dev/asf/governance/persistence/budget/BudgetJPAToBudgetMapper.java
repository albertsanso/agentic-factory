package dev.asf.governance.persistence.budget;

import dev.asf.governance.core.domain.model.Budget;
import dev.asf.governance.core.domain.model.BudgetAmounts;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Arrays;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
class BudgetJPAToBudgetMapper implements Function<BudgetJPA, Budget> {

    @Override
    public Budget apply(BudgetJPA row) {
        return Budget.createExisting(
                new WorkItemId(row.workItemId),
                new BudgetAmounts(row.workItemBudgetUsd, row.runBudgetUsd),
                Arrays.stream(row.exceededRunIds).map(RunId::new).collect(Collectors.toSet()));
    }
}
