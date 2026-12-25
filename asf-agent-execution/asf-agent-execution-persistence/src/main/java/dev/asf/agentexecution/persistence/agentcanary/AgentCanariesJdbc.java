package dev.asf.agentexecution.persistence.agentcanary;

import dev.asf.agentexecution.api.AgentCanaryEnded;
import dev.asf.agentexecution.api.AgentCanaryStarted;
import dev.asf.agentexecution.core.domain.event.AgentCanaryEndedEvent;
import dev.asf.agentexecution.core.domain.event.AgentCanaryStartedEvent;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import dev.asf.agentexecution.core.domain.model.CanaryLimit;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The canaries, in the table {@code agent_canary}. Plain JDBC: a row is inserted, and updated once, when it ends. */
@Repository
public class AgentCanariesJdbc implements AgentCanaries {

    private static final String SELECT = """
            select id, role, version, repositories, min_work_items, max_blocked, max_failed_runs, limit_usd, started_by,
                   started_at, reason, evaluated, status, exceeded, work_items, blocked_work_items, runs, failed_runs,
                   cost_usd, ended_by, ended_at, end_reason
            from agent_execution.agent_canary
            """;

    private final JdbcClient jdbc;
    private final Outbox outbox;

    AgentCanariesJdbc(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    public Optional<AgentCanary> running(String role) {
        return jdbc.sql(SELECT + "where role = ? and status = 'RUNNING'")
                .param(role)
                .query((row, _) -> canary(row))
                .optional();
    }

    @Override
    public List<AgentCanary> running() {
        return jdbc.sql(SELECT + "where status = 'RUNNING' order by role")
                .query((row, _) -> canary(row))
                .list();
    }

    @Override
    public Optional<AgentCanary> find(UUID id) {
        return jdbc.sql(SELECT + "where id = ?")
                .param(id)
                .query((row, _) -> canary(row))
                .optional();
    }

    @Override
    public List<AgentCanary> history(String role) {
        return jdbc.sql(SELECT + "where role = ? order by started_at desc, id")
                .param(role)
                .query((row, _) -> canary(row))
                .list();
    }

    @Override
    @Transactional
    public boolean add(AgentCanary canary) {
        var added = jdbc.sql("""
                        insert into agent_execution.agent_canary
                            (id, role, version, repositories, min_work_items, max_blocked, max_failed_runs, limit_usd,
                             started_by, started_at, reason, evaluated, status)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (role) where status = 'RUNNING' do nothing""")
                .params(
                        canary.id(),
                        canary.role(),
                        canary.version().toString(),
                        canary.repositories().toArray(String[]::new),
                        canary.rules().minWorkItems(),
                        canary.rules().maxBlocked(),
                        canary.rules().maxFailedRuns(),
                        canary.limitUsd(),
                        canary.startedBy(),
                        Timestamp.from(canary.startedAt()),
                        canary.reason(),
                        canary.evaluated(),
                        canary.status().name())
                .update();
        return publishedIf(added, canary);
    }

    @Override
    @Transactional
    public boolean end(AgentCanary canary) {
        var figures = canary.figures();
        var ended = jdbc.sql("""
                        update agent_execution.agent_canary
                        set status = ?, exceeded = ?, work_items = ?, blocked_work_items = ?, runs = ?, failed_runs = ?,
                            cost_usd = ?, ended_by = ?, ended_at = ?, end_reason = ?
                        where id = ? and status = 'RUNNING'""")
                .params(
                        canary.status().name(),
                        canary.exceeded() == null ? null : canary.exceeded().name(),
                        figures.workItems(),
                        figures.blockedWorkItems(),
                        figures.runs(),
                        figures.failedRuns(),
                        figures.costUsd(),
                        canary.endedBy(),
                        Timestamp.from(canary.endedAt()),
                        canary.endReason(),
                        canary.id())
                .update();
        return publishedIf(ended, canary);
    }

    private boolean publishedIf(int stored, AgentCanary canary) {
        if (stored == 0) {
            return false;
        }
        for (var event : canary.getEvents()) {
            outbox.append(published(event));
        }
        return true;
    }

    private static DomainEvent published(org.albertsanso.commons.event.Event event) {
        return switch (event) {
            case AgentCanaryStartedEvent e -> new AgentCanaryStarted(
                    e.canaryId(), e.role(), e.version(), e.actor(), e.evaluated());
            case AgentCanaryEndedEvent e -> new AgentCanaryEnded(
                    e.canaryId(),
                    e.role(),
                    e.version(),
                    e.outcome().name(),
                    e.exceeded() == null ? null : e.exceeded().name(),
                    e.figures().workItems(),
                    e.figures().blockedWorkItems(),
                    e.figures().runs(),
                    e.figures().failedRuns(),
                    e.figures().averageCostUsd(),
                    e.actor());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }

    /**
     * Only what the agent answers for counts: runs that ended with a result, or failed through its fault and not
     * with a question to people. A model call without a price adds nothing.
     */
    @Override
    public CanaryFigures figures(UUID id) {
        return jdbc.sql("""
                        with counted as (
                            select r.id, r.work_item_id, r.status = 'FAILED' as failed,
                                   p.rounds_used_at is not null as rounds_used
                            from agent_execution.agent_pin p
                            join agent_execution.run r on r.work_item_id = p.work_item_id and r.agent_role = p.role
                            where p.canary = ?
                              and (r.status in ('SUCCEEDED', 'DEFECTS_FOUND')
                                   or (r.status = 'FAILED' and r.failure_cause = 'AGENT'
                                       and r.question is not true)))
                        select count(distinct work_item_id) as work_items,
                               count(distinct work_item_id) filter (where failed or rounds_used) as blocked_work_items,
                               count(*) as runs,
                               count(*) filter (where failed) as failed_runs,
                               (select coalesce(sum(u.cost_usd), 0)
                                from counted c
                                join agent_execution.model_call m on m.run_id = c.id
                                join agent_execution.model_usage u on u.call_id = m.id) as cost_usd
                        from counted""")
                .param(id)
                .query((row, _) -> figures(row))
                .single();
    }

    private static CanaryFigures figures(ResultSet row) throws SQLException {
        return new CanaryFigures(
                row.getInt("work_items"),
                row.getInt("blocked_work_items"),
                row.getInt("runs"),
                row.getInt("failed_runs"),
                row.getBigDecimal("cost_usd"));
    }

    private static AgentCanary canary(ResultSet row) throws SQLException {
        var exceeded = row.getString("exceeded");
        var endedAt = row.getTimestamp("ended_at");
        return AgentCanary.createExisting(
                row.getObject("id", UUID.class),
                row.getString("role"),
                AgentVersionNumber.parse(row.getString("version")),
                List.of((String[]) row.getArray("repositories").getArray()),
                new CanaryRules(row.getInt("min_work_items"), row.getInt("max_blocked"), row.getInt("max_failed_runs")),
                row.getBigDecimal("limit_usd"),
                row.getString("started_by"),
                row.getTimestamp("started_at").toInstant(),
                row.getString("reason"),
                row.getBoolean("evaluated"),
                CanaryStatus.valueOf(row.getString("status")),
                exceeded == null ? null : CanaryLimit.valueOf(exceeded),
                endedAt == null ? null : figures(row),
                row.getString("ended_by"),
                endedAt == null ? null : endedAt.toInstant(),
                row.getString("end_reason"));
    }
}
