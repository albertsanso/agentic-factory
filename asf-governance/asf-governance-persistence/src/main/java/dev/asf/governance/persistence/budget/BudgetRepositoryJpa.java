package dev.asf.governance.persistence.budget;

import dev.asf.governance.api.BudgetChanged;
import dev.asf.governance.api.BudgetExceeded;
import dev.asf.governance.api.BudgetScope;
import dev.asf.governance.core.domain.event.BudgetChangedEvent;
import dev.asf.governance.core.domain.event.BudgetExceededEvent;
import dev.asf.governance.core.domain.model.Budget;
import dev.asf.governance.core.domain.port.BudgetRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.util.Optional;
import java.util.function.Consumer;
import org.albertsanso.commons.event.Event;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class BudgetRepositoryJpa implements BudgetRepository {

    private final BudgetRepositoryHelper helper;
    private final BudgetJPAToBudgetMapper toDomain;
    private final BudgetToBudgetJPAMapper toJpa;
    private final Outbox outbox;

    BudgetRepositoryJpa(
            BudgetRepositoryHelper helper,
            BudgetJPAToBudgetMapper toDomain,
            BudgetToBudgetJPAMapper toJpa,
            Outbox outbox) {
        this.helper = helper;
        this.toDomain = toDomain;
        this.toJpa = toJpa;
        this.outbox = outbox;
    }

    @Override
    public Optional<Budget> find(WorkItemId workItemId) {
        return helper.findById(workItemId.value()).map(toDomain);
    }

    @Override
    @Transactional
    public void insertIfAbsent(Budget budget) {
        helper.insertIfAbsent(
                budget.workItemId().value(),
                budget.amounts().workItemUsd(),
                budget.amounts().runUsd());
    }

    @Override
    @Transactional
    public boolean update(WorkItemId workItemId, Consumer<Budget> change) {
        var budget = helper.findByIdForUpdate(workItemId.value()).map(toDomain);
        budget.ifPresent(change.andThen(this::save));
        return budget.isPresent();
    }

    private void save(Budget budget) {
        helper.save(toJpa.apply(budget));
        budget.getEvents().stream().map(BudgetRepositoryJpa::published).forEach(outbox::append);
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case BudgetChangedEvent e -> new BudgetChanged(
                    e.workItemId(), e.workItemUsd(), e.runUsd(), e.actor());
            case BudgetExceededEvent e -> new BudgetExceeded(
                    e.workItemId(), e.runId(), BudgetScope.valueOf(e.scope().name()), e.budgetUsd(), e.costUsd());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
