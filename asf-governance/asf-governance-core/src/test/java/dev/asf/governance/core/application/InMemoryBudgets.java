package dev.asf.governance.core.application;

import dev.asf.governance.core.domain.event.BudgetExceededEvent;
import dev.asf.governance.core.domain.model.Budget;
import dev.asf.governance.core.domain.port.BudgetRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/** Stores copies, as a database does: what a caller holds does not change the stored budget. */
public class InMemoryBudgets implements BudgetRepository {

    private final Map<WorkItemId, Budget> stored = new HashMap<>();
    public final List<BudgetExceededEvent> published = new ArrayList<>();

    @Override
    public Optional<Budget> find(WorkItemId workItemId) {
        return Optional.ofNullable(stored.get(workItemId)).map(InMemoryBudgets::copy);
    }

    @Override
    public void insertIfAbsent(Budget budget) {
        stored.putIfAbsent(budget.workItemId(), copy(budget));
    }

    @Override
    public boolean update(WorkItemId workItemId, Consumer<Budget> change) {
        var budget = find(workItemId);
        budget.ifPresent(loaded -> {
            change.accept(loaded);
            stored.put(workItemId, copy(loaded));
            loaded.getEvents().forEach(event -> published.add((BudgetExceededEvent) event));
        });
        return budget.isPresent();
    }

    private static Budget copy(Budget budget) {
        return Budget.createExisting(budget.workItemId(), budget.amounts(), budget.exceededRuns());
    }
}
