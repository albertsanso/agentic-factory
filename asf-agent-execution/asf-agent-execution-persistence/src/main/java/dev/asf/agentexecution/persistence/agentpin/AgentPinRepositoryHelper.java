package dev.asf.agentexecution.persistence.agentpin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AgentPinRepositoryHelper extends JpaRepository<AgentPinJPA, AgentPinKey> {

    /** Waits for another transaction that inserts the same pin, so that a following read sees the one that holds. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.agent_pin (work_item_id, role, version, canary)
            values (:workItemId, :role, :version, :canary)
            on conflict (work_item_id, role) do nothing""")
    void insertIfAbsent(UUID workItemId, String role, String version, UUID canary);

    /** The first time stays, so that a repeated event changes nothing. */
    @Modifying
    @Query(nativeQuery = true, value = """
            update agent_execution.agent_pin set rounds_used_at = :at
            where work_item_id = :workItemId and role in (:roles) and rounds_used_at is null""")
    void markRoundsUsed(UUID workItemId, List<String> roles, Instant at);

    @Query("select p from AgentPinJPA p where p.key.workItemId = :workItemId order by p.key.role")
    List<AgentPinJPA> findOfWorkItem(UUID workItemId);
}
