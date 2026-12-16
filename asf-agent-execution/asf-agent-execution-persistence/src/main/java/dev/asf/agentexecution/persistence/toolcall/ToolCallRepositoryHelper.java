package dev.asf.agentexecution.persistence.toolcall;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Native queries where JPQL has no equivalent: advisory locks, {@code on conflict} and {@code skip locked}. */
interface ToolCallRepositoryHelper extends JpaRepository<ToolCallJPA, UUID> {

    /** Held until the transaction ends. */
    @Query(nativeQuery = true, value = "select cast(pg_advisory_xact_lock(hashtextextended(:key, 0)) as text)")
    String lock(String key);

    Optional<ToolCallJPA> findByRunIdAndAttemptAndCallId(UUID runId, int attempt, String callId);

    int countByRunIdAndAttempt(UUID runId, int attempt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ToolCallJPA c where c.id = :id")
    Optional<ToolCallJPA> findByIdForUpdate(UUID id);

    /** Skips a call that is being finished right now. */
    @Query(nativeQuery = true, value = """
            select c.* from agent_execution.tool_call c
            where c.decision = 'ALLOWED' and c.outcome is null and not exists (
                select 1 from agent_execution.run r
                where r.id = c.run_id and r.status = 'RUNNING' and r.attempt = c.attempt)
            for update of c skip locked""")
    List<ToolCallJPA> findUnfinishedOfEndedAttemptsForUpdate();

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.tool_call_result (tool_call_id, content)
            values (:toolCallId, :content)
            on conflict (tool_call_id) do nothing""")
    void insertResult(UUID toolCallId, byte[] content);

    @Query(nativeQuery = true, value = "select content from agent_execution.tool_call_result where tool_call_id = :id")
    Optional<byte[]> findResult(UUID id);

    @Modifying
    @Query(nativeQuery = true, value = """
            delete from agent_execution.tool_call_result r using agent_execution.tool_call c
            where c.id = r.tool_call_id and c.run_id = :runId and c.attempt = :attempt""")
    void deleteResults(UUID runId, int attempt);

    @Modifying
    @Query(nativeQuery = true, value = """
            delete from agent_execution.tool_call_result r using agent_execution.tool_call c
            where c.id = r.tool_call_id and not exists (
                select 1 from agent_execution.run run
                where run.id = c.run_id and run.status = 'RUNNING' and run.attempt = c.attempt)""")
    void deleteResultsOfEndedAttempts();
}
