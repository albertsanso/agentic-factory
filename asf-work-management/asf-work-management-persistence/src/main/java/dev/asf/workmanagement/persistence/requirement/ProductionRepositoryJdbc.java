package dev.asf.workmanagement.persistence.requirement;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.port.ProductionRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ProductionRepositoryJdbc implements ProductionRepository {

    private final JdbcClient jdbc;

    ProductionRepositoryJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void record(Collection<WorkItemId> workItems, String version, Instant deployedAt) {
        workItems.forEach(workItem -> jdbc.sql("""
                        insert into work_management.work_item_production as known (work_item_id, version, deployed_at)
                        values (?, ?, ?)
                        on conflict (work_item_id) do update
                            set version = case when excluded.deployed_at < known.deployed_at
                                    then coalesce(excluded.version, known.version)
                                    else coalesce(known.version, excluded.version) end,
                                deployed_at = least(known.deployed_at, excluded.deployed_at)""")
                .params(workItem.value(), version, Timestamp.from(deployedAt))
                .update());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Produced> deployed(Instant from, Instant until) {
        return jdbc.sql("""
                        select work_item_id, deployed_at from work_management.work_item_production
                        where deployed_at >= ? and deployed_at < ?""")
                .params(Timestamp.from(from), Timestamp.from(until))
                .query((row, _) -> new Produced(
                        new WorkItemId(row.getObject("work_item_id", UUID.class)),
                        row.getTimestamp("deployed_at").toInstant()))
                .list();
    }
}
