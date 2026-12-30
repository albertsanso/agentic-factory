package dev.asf.governance.persistence.gate;

import dev.asf.governance.core.domain.model.GateStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface GateRepositoryHelper extends JpaRepository<GateJPA, UUID> {

    /** Returns 1 if the gate was stored, 0 if there is one with its ID. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into governance.gate
                (id, work_item_id, stage, run_id, requester, tier, required_roles, subject, change_digest, evidence,
                 opened_at, status, needs_signature)
            values (:id, :workItemId, :stage, :runId, :requester, :tier, :requiredRoles, :subject, :changeDigest, :evidence,
                    :openedAt, 'OPEN', :needsSignature)
            on conflict (id) do nothing""")
    int insertIfAbsent(
            UUID id,
            UUID workItemId,
            String stage,
            UUID runId,
            String requester,
            int tier,
            String requiredRoles,
            String subject,
            String changeDigest,
            String evidence,
            Instant openedAt,
            boolean needsSignature);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from GateJPA g where g.id = :id")
    Optional<GateJPA> findByIdForUpdate(UUID id);

    List<GateJPA> findByStatusOrderByOpenedAtAscIdAsc(GateStatus status);

    List<GateJPA> findByWorkItemIdOrderByOpenedAtDescIdDesc(UUID workItemId);

    /** The IDs are one array, as a statement takes only so many parameters. */
    @Query(nativeQuery = true, value = """
            select distinct work_item_id from governance.gate
            where work_item_id = any(:workItemIds) and subject = 'CHANGE' and status = 'CHANGES_REQUESTED'""")
    List<UUID> findWithChangesRequested(UUID[] workItemIds);
}
