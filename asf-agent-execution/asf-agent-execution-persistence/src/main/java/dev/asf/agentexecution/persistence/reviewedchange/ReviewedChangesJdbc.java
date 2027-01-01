package dev.asf.agentexecution.persistence.reviewedchange;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ReviewCounts;
import dev.asf.agentexecution.core.domain.model.ReviewedChange;
import dev.asf.agentexecution.core.domain.port.ReviewedChanges;
import java.sql.Timestamp;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The table {@code reviewed_change}. Plain JDBC: rows are only inserted and counted. */
@Repository
public class ReviewedChangesJdbc implements ReviewedChanges {

    private final JdbcClient jdbc;

    ReviewedChangesJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void add(ReviewedChange change) {
        jdbc.sql("""
                        insert into agent_execution.reviewed_change (work_item_id, role, version, defect, reviewed_at)
                        values (?, ?, ?, ?, ?)
                        on conflict (work_item_id) do nothing""")
                .params(
                        change.workItemId().value(),
                        change.role(),
                        change.version().toString(),
                        change.defect(),
                        Timestamp.from(change.reviewedAt()))
                .update();
    }

    @Override
    public Map<AgentVersionNumber, ReviewCounts> of(String role) {
        return jdbc.sql("""
                        select version, count(*) as reviewed, count(*) filter (where defect) as defects
                        from agent_execution.reviewed_change where role = ? group by version""")
                .param(role)
                .query((row, _) -> Map.entry(
                        AgentVersionNumber.parse(row.getString("version")),
                        new ReviewCounts(row.getInt("reviewed"), row.getInt("defects"))))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
