package dev.asf.workmanagement.persistence;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.core.Intent;
import dev.asf.workmanagement.core.WorkItem;
import dev.asf.workmanagement.core.WorkItemRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcWorkItemRepository implements WorkItemRepository {

    private static final String SELECT =
            "select id, intent_id, repository, description, status, stage, blocked_reason"
                    + " from work_management.work_item where id = ?";

    private final JdbcClient jdbc;
    private final Outbox outbox;

    public JdbcWorkItemRepository(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void create(Intent intent, WorkItem workItem, DomainEvent event) {
        jdbc.sql("""
                        insert into work_management.intent (id, channel, requester, repository, text, received_at)
                        values (?, ?, ?, ?, ?, ?)""")
                .params(
                        intent.id(),
                        intent.channel(),
                        intent.requester(),
                        intent.repository(),
                        intent.text(),
                        intent.receivedAt().atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql("""
                        insert into work_management.work_item (id, intent_id, repository, description, status)
                        values (?, ?, ?, ?, ?)""")
                .params(
                        workItem.id().value(),
                        workItem.intentId(),
                        workItem.repository(),
                        workItem.description(),
                        workItem.status().name())
                .update();
        outbox.append(event);
    }

    @Override
    public Optional<WorkItem> find(WorkItemId id) {
        return jdbc.sql(SELECT).param(id.value()).query(JdbcWorkItemRepository::map).optional();
    }

    @Override
    @Transactional
    public void update(WorkItemId id, UnaryOperator<WorkItem> change) {
        var current = jdbc.sql(SELECT + " for update")
                .param(id.value())
                .query(JdbcWorkItemRepository::map)
                .single();
        var next = change.apply(current);
        jdbc.sql("update work_management.work_item set status = ?, stage = ?, blocked_reason = ? where id = ?")
                .params(next.status().name(), next.stage(), next.blockedReason(), id.value())
                .update();
    }

    private static WorkItem map(ResultSet rs, int row) throws SQLException {
        return new WorkItem(
                new WorkItemId(rs.getObject("id", UUID.class)),
                rs.getObject("intent_id", UUID.class),
                rs.getString("repository"),
                rs.getString("description"),
                WorkItemStatus.valueOf(rs.getString("status")),
                rs.getString("stage"),
                rs.getString("blocked_reason"));
    }
}
