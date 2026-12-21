package dev.asf.agentexecution.persistence.egressrequest;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface EgressRequestRepositoryHelper extends JpaRepository<EgressRequestJPA, UUID> {

    /**
     * A repeat is ignored. One that first arrived without a tool call and now comes with one gets the tool call:
     * the one that ran the command is the better source.
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.egress_request
                (id, run_id, attempt, sequence, tool_call_id, requested_at, host, port, decision, reason)
            values (:id, :runId, :attempt, :sequence, :toolCallId, :requestedAt, :host, :port, :decision, :reason)
            on conflict (run_id, attempt, sequence) do update
                set tool_call_id = excluded.tool_call_id
                where agent_execution.egress_request.tool_call_id is null and excluded.tool_call_id is not null""")
    void insert(
            UUID id,
            UUID runId,
            int attempt,
            long sequence,
            UUID toolCallId,
            Instant requestedAt,
            String host,
            int port,
            String decision,
            String reason);
}
