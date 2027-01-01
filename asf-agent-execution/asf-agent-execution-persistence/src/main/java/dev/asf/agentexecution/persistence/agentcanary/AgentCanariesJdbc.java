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
import dev.asf.agentexecution.core.domain.model.RoleWork;
import dev.asf.agentexecution.core.domain.model.VersionCost;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The canaries, in the table {@code agent_canary}. Plain JDBC: a row is inserted, and updated when it is ready and when it ends. */
@Repository
public class AgentCanariesJdbc implements AgentCanaries {

    private static final String SELECT = """
            select id, role, version, repositories, min_work_items, max_blocked, max_failed_runs, limit_usd, started_by,
                   started_at, reason, evaluated, status, exceeded, work_items, blocked_work_items, runs, failed_runs,
                   cost_usd, ended_by, ended_at, end_reason, ready_at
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
     * with a question to people. {@code r} is the run.
     */
    private static final String COUNTS = """
            (r.status in ('SUCCEEDED', 'DEFECTS_FOUND')
             or (r.status = 'FAILED' and r.failure_cause = 'AGENT' and r.question is not true))""";

    /** The runs of the role of each pin {@code p}. A trial and a proposal have no pin, so they are never among them. */
    private static final String RUNS_OF_PINS = """
            agent_execution.agent_pin p
            join agent_execution.run r on r.work_item_id = p.work_item_id and r.agent_role = p.role""";

    /** A model call without a price adds nothing. */
    @Override
    public CanaryFigures figures(UUID id) {
        return jdbc.sql("""
                        with counted as (
                            select r.id, r.work_item_id, r.status = 'FAILED' as failed,
                                   p.rounds_used_at is not null as rounds_used,
                                   exists (select 1 from agent_execution.reviewed_change c
                                           where c.work_item_id = p.work_item_id and c.role = p.role
                                             and c.defect) as defective
                            from %s
                            where p.canary = ? and %s)
                        select count(distinct work_item_id) as work_items,
                               count(distinct work_item_id) filter (where failed or rounds_used or defective)
                                   as blocked_work_items,
                               count(*) as runs,
                               count(*) filter (where failed) as failed_runs,
                               (select coalesce(sum(u.cost_usd), 0)
                                from counted c
                                join agent_execution.model_call m on m.run_id = c.id
                                join agent_execution.model_usage u on u.call_id = m.id) as cost_usd
                        from counted""".formatted(RUNS_OF_PINS, COUNTS))
                .param(id)
                .query((row, _) -> figures(row))
                .single();
    }

    @Override
    public VersionCost cost(String role, AgentVersionNumber version, Instant from) {
        return jdbc.sql("""
                        with counted as (
                            select r.id, r.work_item_id
                            from %s
                            where p.role = ? and p.version = ? and r.requested_at >= ? and %s)
                        select (select count(distinct work_item_id) from counted) as work_items,
                               coalesce(sum(u.cost_usd), 0) as cost_usd,
                               count(*) = count(u.cost_usd) as complete
                        from counted c
                        join agent_execution.model_call m on m.run_id = c.id
                        join agent_execution.model_usage u on u.call_id = m.id""".formatted(RUNS_OF_PINS, COUNTS))
                .params(role, version.toString(), Timestamp.from(from))
                .query((row, _) -> new VersionCost(
                        row.getInt("work_items"), row.getBigDecimal("cost_usd"), row.getBoolean("complete")))
                .single();
    }

    @Override
    public List<RoleWork> work(UUID canary) {
        return work("select p.work_item_id, p.role from agent_execution.agent_pin p where p.canary = ?", canary);
    }

    @Override
    public List<RoleWork> work(
            String role, AgentVersionNumber version, List<String> repositories, Instant from, Instant until) {
        return work(
                """
                        select p.work_item_id, p.role
                        from %s
                        where p.role = ? and p.version = ? and r.repository = any(?)
                        group by p.work_item_id, p.role
                        having min(r.requested_at) >= ? and min(r.requested_at) < ?""".formatted(RUNS_OF_PINS),
                role, version.toString(), repositories.toArray(String[]::new), Timestamp.from(from),
                Timestamp.from(until));
    }

    /** For each work item and role that {@code chosen} selects. */
    private List<RoleWork> work(String chosen, Object... parameters) {
        return jdbc.sql("""
                        with chosen as (%s),
                        counted as (
                            select r.id, r.work_item_id, r.ended_at - r.claimed_at as run_time
                            from chosen p
                            join agent_execution.run r on r.work_item_id = p.work_item_id and r.agent_role = p.role
                            where %s),
                        times as (
                            select work_item_id, count(*) as runs, count(*) - count(run_time) as untimed_runs,
                                   coalesce(extract(epoch from sum(run_time)), 0) as seconds
                            from counted group by work_item_id),
                        costs as (
                            select c.work_item_id, sum(u.cost_usd) as cost_usd, count(*) = count(u.cost_usd) as complete
                            from counted c
                            join agent_execution.model_call m on m.run_id = c.id
                            join agent_execution.model_usage u on u.call_id = m.id
                            group by c.work_item_id)
                        select p.work_item_id, coalesce(t.runs, 0) as runs, coalesce(t.untimed_runs, 0) as untimed_runs,
                               coalesce(t.seconds, 0) as seconds, coalesce(c.cost_usd, 0) as cost_usd,
                               coalesce(c.complete, true) as complete
                        from chosen p
                        left join times t on t.work_item_id = p.work_item_id
                        left join costs c on c.work_item_id = p.work_item_id
                        order by p.work_item_id""".formatted(chosen, COUNTS))
                .params(parameters)
                .query((row, _) -> new RoleWork(
                        new WorkItemId(row.getObject("work_item_id", UUID.class)),
                        row.getInt("runs"),
                        row.getBigDecimal("cost_usd"),
                        row.getBoolean("complete"),
                        Duration.ofMillis(row.getBigDecimal("seconds").movePointRight(3).longValue()),
                        row.getInt("untimed_runs")))
                .list();
    }

    @Override
    @Transactional
    public void ready(UUID id, Instant at) {
        jdbc.sql("""
                        update agent_execution.agent_canary set ready_at = ?
                        where id = ? and status = 'RUNNING' and ready_at is null""")
                .params(Timestamp.from(at), id)
                .update();
    }

    @Override
    public List<AgentCanary> fellBackSince(Instant from) {
        return jdbc.sql(SELECT + "where status = 'FELL_BACK' and ended_at >= ? order by ended_at, id")
                .param(Timestamp.from(from))
                .query((row, _) -> canary(row))
                .list();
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
        var readyAt = row.getTimestamp("ready_at");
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
                row.getString("end_reason"),
                readyAt == null ? null : readyAt.toInstant());
    }
}
