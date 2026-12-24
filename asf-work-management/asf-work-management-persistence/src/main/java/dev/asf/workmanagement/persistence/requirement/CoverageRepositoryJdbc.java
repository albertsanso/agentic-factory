package dev.asf.workmanagement.persistence.requirement;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.CriterionCoverage;
import dev.asf.workmanagement.core.domain.port.CoverageRepository;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class CoverageRepositoryJdbc implements CoverageRepository {

    private final JdbcClient jdbc;

    CoverageRepositoryJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void record(WorkItemId workItemId, Map<String, CriterionCoverage> coverage) {
        coverage.forEach((criterion, found) -> jdbc.sql("""
                        insert into work_management.criterion_coverage (work_item_id, criterion, covered, tests)
                        values (?, ?, ?, ?) on conflict do nothing""")
                .params(workItemId.value(), criterion, found.covered(), found.tests().toArray(String[]::new))
                .update());
    }
}
