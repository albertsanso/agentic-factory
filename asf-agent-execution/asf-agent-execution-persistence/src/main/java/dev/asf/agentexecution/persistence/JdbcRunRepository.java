package dev.asf.agentexecution.persistence;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.api.RunStarted;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.core.RunRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcRunRepository implements RunRepository {

    private final JdbcClient jdbc;
    private final Outbox outbox;

    public JdbcRunRepository(JdbcClient jdbc, Outbox outbox) {
        this.jdbc = jdbc;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void insertIfAbsent(RunId runId, AgentTask task) {
        jdbc.sql("""
                        insert into agent_execution.run (id, work_item_id, stage, agent_role, repository, instructions, status)
                        values (?, ?, ?, ?, ?, ?, 'QUEUED') on conflict (id) do nothing""")
                .params(
                        runId.value(),
                        task.workItemId().value(),
                        task.stage(),
                        task.agentRole(),
                        task.repository(),
                        task.instructions())
                .update();
    }

    @Override
    @Transactional
    public Optional<Claim> claimNext(Instant now, Instant leaseUntil, int maxAttempts, String tokenHash) {
        var claimed = jdbc.sql("""
                        update agent_execution.run
                        set status = 'RUNNING', attempt = attempt + 1, lease_until = :leaseUntil,
                            token_hash = :tokenHash, workspace_opened = false
                        where id = (
                            select id from agent_execution.run
                            where status = 'QUEUED' or (status = 'RUNNING' and lease_until < :now and attempt < :maxAttempts)
                            order by requested_at limit 1
                            for update skip locked)
                        returning id, attempt, work_item_id, stage, agent_role, repository, instructions""")
                .param("tokenHash", tokenHash)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .param("maxAttempts", maxAttempts)
                .param("leaseUntil", leaseUntil.atOffset(ZoneOffset.UTC))
                .query(JdbcRunRepository::claim)
                .optional();
        claimed.ifPresent(run -> outbox.append(
                new RunStarted(run.runId(), run.task().workItemId(), run.task().stage(), run.attempt())));
        return claimed;
    }

    @Override
    @Transactional
    public void failExhausted(Instant now, int maxAttempts) {
        var reason = "The agent worker stopped responding on all %d attempts".formatted(maxAttempts);
        jdbc.sql("""
                        update agent_execution.run set status = 'FAILED', result = ?, lease_until = null
                        where status = 'RUNNING' and lease_until < ? and attempt >= ?
                        returning id, work_item_id, stage""")
                .params(reason, now.atOffset(ZoneOffset.UTC), maxAttempts)
                .query((rs, _) -> new RunFailed(
                        new RunId(rs.getObject("id", UUID.class)),
                        new WorkItemId(rs.getObject("work_item_id", UUID.class)),
                        rs.getString("stage"),
                        reason))
                .list()
                .forEach(outbox::append);
    }

    @Override
    public List<StageOutput> outputs(WorkItemId workItemId) {
        return jdbc.sql("""
                        select stage, agent_role, output from agent_execution.run
                        where work_item_id = ? and status = 'SUCCEEDED' order by requested_at""")
                .param(workItemId.value())
                .query(StageOutput.class)
                .list();
    }

    @Override
    public Optional<CodeChange> changes(WorkItemId workItemId) {
        return jdbc.sql("""
                        select base_commit, patch from agent_execution.run
                        where work_item_id = ? and status = 'SUCCEEDED' and patch is not null
                        order by requested_at desc limit 1""")
                .param(workItemId.value())
                .query(CodeChange.class)
                .optional();
    }

    @Override
    public Optional<ActiveRun> findActive(String tokenHash, Instant now) {
        return jdbc.sql("""
                        select id, attempt, work_item_id, stage, agent_role, repository, instructions, workspace_opened
                        from agent_execution.run
                        where token_hash = ? and status = 'RUNNING' and lease_until >= ?""")
                .params(tokenHash, now.atOffset(ZoneOffset.UTC))
                .query((rs, row) -> new ActiveRun(claim(rs, row), rs.getBoolean("workspace_opened")))
                .optional();
    }

    @Override
    public boolean openWorkspace(RunId runId, int attempt) {
        return jdbc.sql("""
                        update agent_execution.run set workspace_opened = true
                        where id = ? and attempt = ? and status = 'RUNNING'""")
                        .params(runId.value(), attempt)
                        .update()
                == 1;
    }

    @Override
    public Optional<Boolean> workspaceOpened(RunId runId, int attempt) {
        return jdbc.sql("""
                        select workspace_opened from agent_execution.run
                        where id = ? and attempt = ? and status = 'RUNNING'""")
                .params(runId.value(), attempt)
                .query(Boolean.class)
                .optional();
    }

    private static Claim claim(ResultSet rs, int row) throws SQLException {
        return new Claim(
                new RunId(rs.getObject("id", UUID.class)),
                rs.getInt("attempt"),
                new AgentTask(
                        new WorkItemId(rs.getObject("work_item_id", UUID.class)),
                        rs.getString("stage"),
                        rs.getString("agent_role"),
                        rs.getString("repository"),
                        rs.getString("instructions")));
    }

    @Override
    public boolean renew(RunId runId, int attempt, Instant leaseUntil) {
        return jdbc.sql("""
                        update agent_execution.run set lease_until = ?
                        where id = ? and attempt = ? and status = 'RUNNING'""")
                        .params(leaseUntil.atOffset(ZoneOffset.UTC), runId.value(), attempt)
                        .update()
                == 1;
    }

    @Override
    @Transactional
    public void finish(RunId runId, int attempt, RunResult result, CodeChange changes) {
        var status = result instanceof RunResult.Succeeded ? "SUCCEEDED" : "FAILED";
        var detail =
                switch (result) {
                    case RunResult.Succeeded(var summary, _) -> summary;
                    case RunResult.Failed(var reason) -> reason;
                };
        var output = result instanceof RunResult.Succeeded(_, var text) ? text : null;
        jdbc.sql("""
                        update agent_execution.run set status = ?, result = ?, output = ?, base_commit = ?, patch = ?, lease_until = null
                        where id = ? and attempt = ? and status = 'RUNNING'
                        returning work_item_id, stage""")
                .params(
                        status,
                        detail,
                        output,
                        changes == null ? null : changes.baseCommit(),
                        changes == null ? null : changes.patch(),
                        runId.value(),
                        attempt)
                .query((rs, _) -> event(
                        runId, new WorkItemId(rs.getObject("work_item_id", UUID.class)), rs.getString("stage"), result))
                .optional()
                .ifPresent(outbox::append);
    }

    private static DomainEvent event(RunId runId, WorkItemId workItemId, String stage, RunResult result) {
        return switch (result) {
            case RunResult.Succeeded _ -> new RunCompleted(runId, workItemId, stage);
            case RunResult.Failed(var reason) -> new RunFailed(runId, workItemId, stage, reason);
        };
    }
}
