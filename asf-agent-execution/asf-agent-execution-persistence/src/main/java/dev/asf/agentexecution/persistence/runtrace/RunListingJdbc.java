package dev.asf.agentexecution.persistence.runtrace;

import dev.asf.agentexecution.core.RunFilter;
import dev.asf.agentexecution.core.RunSummary;
import dev.asf.agentexecution.core.domain.port.RunListing;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * One query for a page: the runs are chosen first, and their cost and times are added up for those alone. A row that an
 * earlier release wrote has no purpose, and {@code trial} says it.
 */
@Repository
public class RunListingJdbc implements RunListing {

    private static final String PURPOSE = "coalesce(r.purpose, case when r.trial then 'TRIAL' else 'WORK' end)";

    private final JdbcClient jdbc;

    RunListingJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<RunSummary> find(RunFilter filter, Position after, int limit) {
        var where = new ArrayList<String>();
        var params = new ArrayList<Object>();
        if (filter.agentRole() != null) {
            where.add("r.agent_role = ?");
            params.add(filter.agentRole());
        }
        if (filter.status() != null) {
            where.add("r.status = ?");
            params.add(filter.status().name());
        }
        if (filter.repository() != null) {
            where.add("r.repository = ?");
            params.add(filter.repository());
        }
        if (filter.purpose() != null) {
            where.add(PURPOSE + " = ?");
            params.add(filter.purpose().name());
        }
        if (after != null) {
            where.add("(r.requested_at, r.id) < (?, ?)");
            params.add(after.requestedAt().atOffset(ZoneOffset.UTC));
            params.add(after.runId());
        }
        params.add(limit);
        var sql = """
                with page as (
                    select r.id, r.agent_role, r.agent_version, r.stage, r.task, r.repository, r.status, r.attempt,
                           r.work_item_id, r.requested_at, r.replay_of, %s as purpose
                    from agent_execution.run r
                    %s
                    order by r.requested_at desc, r.id desc
                    limit ?)
                select p.*, times.started_at, times.duration_ms, cost.usd, cost.unpriced
                from page p
                left join lateral (
                    select min(a.claimed_at) filter (where a.attempt = 1) as started_at,
                           case when count(*) filter (where a.claimed_at is not null and (a.ended_at is not null
                                     or (p.status = 'RUNNING' and a.attempt = p.attempt))) = p.attempt
                                then cast(sum(extract(epoch from
                                     greatest(coalesce(a.ended_at, now()) - a.claimed_at, interval '0'))) * 1000
                                     as bigint)
                           end as duration_ms
                    from agent_execution.run_attempt a
                    where a.run_id = p.id and a.attempt <= p.attempt) times on true
                left join lateral (
                    select sum(u.cost_usd) as usd, count(u.call_id) - count(u.cost_usd) as unpriced
                    from agent_execution.model_call c
                    join agent_execution.model_usage u on u.call_id = c.id
                    where c.run_id = p.id) cost on true
                order by p.requested_at desc, p.id desc"""
                .formatted(PURPOSE, where.isEmpty() ? "" : "where " + String.join(" and ", where));
        return jdbc.sql(sql).params(params).query((row, _) -> summary(row)).list();
    }

    private static RunSummary summary(ResultSet row) throws SQLException {
        var purpose = row.getString("purpose");
        var subject = row.getObject("work_item_id", UUID.class);
        var work = purpose.equals("WORK");
        var cost = row.getBigDecimal("usd");
        var duration = row.getObject("duration_ms", Long.class);
        return new RunSummary(
                row.getObject("id", UUID.class),
                row.getString("agent_role"),
                row.getString("agent_version"),
                row.getString("stage"),
                row.getString("task"),
                row.getString("repository"),
                purpose,
                row.getString("status"),
                work ? subject : null,
                work ? null : subject,
                instant(row, "requested_at"),
                instant(row, "started_at"),
                // A run that nobody claimed has not worked at all.
                row.getInt("attempt") == 0 ? Long.valueOf(0) : duration,
                cost == null ? BigDecimal.ZERO : cost,
                row.getLong("unpriced") == 0,
                row.getObject("replay_of", UUID.class));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
