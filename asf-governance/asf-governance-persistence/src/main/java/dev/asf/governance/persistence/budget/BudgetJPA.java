package dev.asf.governance.persistence.budget;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Row of {@code governance.budget}. */
@Entity
@Table(name = "budget", schema = "governance")
class BudgetJPA {

    @Id
    @Column(name = "work_item_id")
    UUID workItemId;

    @Column(name = "work_item_budget_usd", nullable = false)
    BigDecimal workItemBudgetUsd;

    @Column(name = "run_budget_usd", nullable = false)
    BigDecimal runBudgetUsd;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "exceeded_run_ids", nullable = false)
    UUID[] exceededRunIds;
}
