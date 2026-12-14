package dev.asf.governance.persistence.budget;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface BudgetRepositoryHelper extends JpaRepository<BudgetJPA, UUID> {

    /** Waits for another insert of the same work item to commit, and then does nothing. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into governance.budget (work_item_id, work_item_budget_usd, run_budget_usd, exceeded_run_ids)
            values (:workItemId, :workItemBudgetUsd, :runBudgetUsd, '{}')
            on conflict (work_item_id) do nothing""")
    void insertIfAbsent(UUID workItemId, BigDecimal workItemBudgetUsd, BigDecimal runBudgetUsd);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BudgetJPA b where b.workItemId = :workItemId")
    Optional<BudgetJPA> findByIdForUpdate(UUID workItemId);
}
