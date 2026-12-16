package dev.asf.agentexecution.persistence.agentpin;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AgentPinRepositoryHelper extends JpaRepository<AgentPinJPA, AgentPinKey> {

    /** Waits for another transaction that inserts the same pin, so that a following read sees the one that holds. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.agent_pin (work_item_id, role, version)
            values (:workItemId, :role, :version)
            on conflict (work_item_id, role) do nothing""")
    void insertIfAbsent(UUID workItemId, String role, String version);

    @Query("select p from AgentPinJPA p where p.key.workItemId = :workItemId order by p.key.role")
    List<AgentPinJPA> findOfWorkItem(UUID workItemId);
}
