package dev.asf.agentexecution.persistence.modelcall;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface ModelCallRepositoryHelper extends JpaRepository<ModelCallJPA, UUID> {

    /** Returns 0 if the call is stored already. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.model_call (id, run_id, answered_at, attempt, shortened)
            values (:id, :runId, :answeredAt, cast(:attempt as integer), :shortened)
            on conflict (id) do nothing""")
    int insertIfAbsent(UUID id, UUID runId, Instant answeredAt, Integer attempt, boolean shortened);

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.model_usage (call_id, position, model, input_tokens, cache_write_5m_tokens,
                cache_write_1h_tokens, cache_read_tokens, output_tokens, cost_usd)
            values (:callId, :position, :model, :inputTokens, :cacheWrite5mTokens,
                :cacheWrite1hTokens, :cacheReadTokens, :outputTokens, :costUsd)""")
    void insertUsage(
            UUID callId,
            int position,
            String model,
            long inputTokens,
            long cacheWrite5mTokens,
            long cacheWrite1hTokens,
            long cacheReadTokens,
            long outputTokens,
            BigDecimal costUsd);

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.model_call_content (call_id, run_id, work_item_id, attempt, first_turn,
                answered_at, sha256, content, omitted)
            values (:callId, :runId, :workItemId, :attempt, :firstTurn, :answeredAt, :sha256, :content, :omitted)
            on conflict (call_id) do nothing""")
    void insertContent(
            UUID callId,
            UUID runId,
            UUID workItemId,
            int attempt,
            int firstTurn,
            Instant answeredAt,
            String sha256,
            byte[] content,
            String omitted);

    /** A repeated redaction, from a conversation that was sent again, leaves one row. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.model_redaction (run_id, place, kind)
            values (:runId, :place, :kind)
            on conflict do nothing""")
    void insertRedaction(UUID runId, String place, String kind);

    @Query("""
            select new dev.asf.agentexecution.persistence.modelcall.CostRow(
                sum(u.costUsd), count(u.callId) - count(u.costUsd))
            from ModelCallJPA c
            join ModelUsageJPA u on u.callId = c.id
            where c.runId = :runId""")
    CostRow costOfRun(UUID runId);

    @Query("""
            select new dev.asf.agentexecution.persistence.modelcall.CostRow(
                sum(u.costUsd), count(u.callId) - count(u.costUsd))
            from RunJPA r
            join ModelCallJPA c on c.runId = r.id
            join ModelUsageJPA u on u.callId = c.id
            where r.workItemId = :workItemId""")
    CostRow costOfWorkItem(UUID workItemId);

    /** A row for each work item that has a run, also if no run called a model. */
    @Query("""
            select new dev.asf.agentexecution.persistence.modelcall.WorkItemCostRow(
                r.workItemId, sum(u.costUsd), count(u.callId) - count(u.costUsd))
            from RunJPA r
            left join ModelCallJPA c on c.runId = r.id
            left join ModelUsageJPA u on u.callId = c.id
            where r.workItemId in :workItemIds
            group by r.workItemId""")
    List<WorkItemCostRow> costOfWorkItems(Collection<UUID> workItemIds);

    @Query("""
            select new dev.asf.agentexecution.persistence.modelcall.RoleCostRow(
                r.workItemId, r.agentRole, sum(u.costUsd), count(u.callId) - count(u.costUsd))
            from RunJPA r
            left join ModelCallJPA c on c.runId = r.id
            left join ModelUsageJPA u on u.callId = c.id
            where r.workItemId in :workItemIds
            group by r.workItemId, r.agentRole""")
    List<RoleCostRow> costByRole(Collection<UUID> workItemIds);

    @Query("""
            select new dev.asf.agentexecution.persistence.modelcall.UsageRow(
                r.id, r.stage, r.agentRole, r.agentVersion, r.status, r.attempt, c.id, u.model, u.inputTokens,
                u.cacheWrite5mTokens, u.cacheWrite1hTokens, u.cacheReadTokens, u.outputTokens, u.costUsd,
                r.task)
            from RunJPA r
            left join ModelCallJPA c on c.runId = r.id
            left join ModelUsageJPA u on u.callId = c.id
            where r.workItemId = :workItemId
            order by r.requestedAt, r.id, c.answeredAt, c.id, u.position""")
    List<UsageRow> findUsage(UUID workItemId);
}
