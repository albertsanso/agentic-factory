package dev.asf.workmanagement.persistence.planning;

import dev.asf.workmanagement.core.domain.port.PlanningTransactions;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The lock is that on the row of the project in {@code project_planning}. */
@Repository
public class PlanningTransactionsJdbc implements PlanningTransactions {

    private final JdbcClient jdbc;

    PlanningTransactionsJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public <T> T inProject(String project, Supplier<T> work) {
        jdbc.sql("insert into work_management.project_planning (project) values (?) on conflict do nothing")
                .param(project)
                .update();
        jdbc.sql("select project from work_management.project_planning where project = ? for update")
                .param(project)
                .query(String.class)
                .single();
        return work.get();
    }
}
