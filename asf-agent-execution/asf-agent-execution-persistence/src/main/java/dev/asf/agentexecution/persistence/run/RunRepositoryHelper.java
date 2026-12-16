package dev.asf.agentexecution.persistence.run;

import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.model.StageReport;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Native queries where JPQL has no equivalent: {@code on conflict} and {@code skip locked}. */
interface RunRepositoryHelper extends JpaRepository<RunJPA, UUID> {

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.run
                (id, work_item_id, stage, agent_role, agent_version, repository, instructions, status)
            values (:id, :workItemId, :stage, :agentRole, :agentVersion, :repository, :instructions, :status)
            on conflict (id) do nothing""")
    void insertIfAbsent(
            UUID id,
            UUID workItemId,
            String stage,
            String agentRole,
            String agentVersion,
            String repository,
            String instructions,
            String status);

    Optional<RunJPA> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RunJPA r where r.id = :id")
    Optional<RunJPA> findByIdForUpdate(UUID id);

    @Query(nativeQuery = true, value = """
            select * from agent_execution.run
            where status = 'QUEUED' or (status = 'RUNNING' and lease_until < :now and attempt < :maxAttempts)
            order by requested_at limit 1
            for update skip locked""")
    Optional<RunJPA> findNextClaimableForUpdate(Instant now, int maxAttempts);

    /** Skips a locked run: its worker is reporting after all, or another process is already failing it. */
    @Query(nativeQuery = true, value = """
            select * from agent_execution.run
            where status = 'RUNNING' and lease_until < :now and attempt >= :maxAttempts
            for update skip locked""")
    List<RunJPA> findExhaustedForUpdate(Instant now, int maxAttempts);

    /** Waits for a run that is being claimed or reported, so that none is missed. */
    @Query(nativeQuery = true, value = """
            select * from agent_execution.run
            where work_item_id = :workItemId and status in ('QUEUED', 'RUNNING')
            for update""")
    List<RunJPA> findUnfinishedForUpdate(UUID workItemId);

    @Query("""
            select new dev.asf.agentexecution.core.domain.model.StageReport(
                r.stage, r.agentRole, r.output, case when r.status = DEFECTS_FOUND then true else false end)
            from RunJPA r
            where r.workItemId = :workItemId and r.status in (SUCCEEDED, DEFECTS_FOUND)
            order by r.requestedAt""")
    List<StageReport> findOutputs(UUID workItemId);

    Optional<RunJPA> findFirstByWorkItemIdAndStatusInAndRiskTierNotNullOrderByRiskTierDescRequestedAtAsc(
            UUID workItemId, Collection<RunStatus> statuses);

    /** The newest of the changes of finished runs and the imported changes. */
    @Query(nativeQuery = true, value = """
            select base_commit as "baseCommit", patch as "patch", three_way as "threeWay" from (
                select base_commit, patch, false as three_way, requested_at as at
                from agent_execution.run
                where work_item_id = :workItemId and status in ('SUCCEEDED', 'DEFECTS_FOUND') and patch is not null
                union all
                select base_commit, patch, three_way, imported_at as at
                from agent_execution.imported_change
                where work_item_id = :workItemId
            ) c order by at desc limit 1""")
    Optional<ChangesRow> findLatestChanges(UUID workItemId);

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into agent_execution.imported_change (import_id, work_item_id, base_commit, patch, three_way)
            values (:importId, :workItemId, :baseCommit, :patch, :threeWay)
            on conflict (import_id) do nothing""")
    void insertImport(UUID importId, UUID workItemId, String baseCommit, String patch, boolean threeWay);

    interface ChangesRow {

        String getBaseCommit();

        String getPatch();

        boolean getThreeWay();
    }
}
