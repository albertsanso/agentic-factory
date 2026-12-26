package dev.asf.agentexecution.persistence.run;

import dev.asf.agentexecution.core.domain.model.RunStatus;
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
                (id, work_item_id, stage, agent_role, agent_version, repository, instructions, status, trial, purpose,
                 task, start_commit, start_change, start_sha256, start_merge, start_three_way, replay_of, requested_by)
            values (:id, :workItemId, :stage, :agentRole, :agentVersion, :repository, :instructions, :status,
                    :trial, :purpose, :task, :startCommit, cast(:startChange as uuid), :startSha256, cast(:startMerge as uuid),
                    :startThreeWay, cast(:replayOf as uuid), :requestedBy)
            on conflict do nothing""")
    int insertIfAbsent(
            UUID id,
            UUID workItemId,
            String stage,
            String agentRole,
            String agentVersion,
            String repository,
            String instructions,
            String status,
            boolean trial,
            String purpose,
            String task,
            String startCommit,
            UUID startChange,
            String startSha256,
            UUID startMerge,
            boolean startThreeWay,
            UUID replayOf,
            String requestedBy);

    Optional<RunJPA> findByTokenHash(String tokenHash);

    List<RunJPA> findByReplayOfOrderByRequestedAtAsc(UUID replayOf);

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

    Optional<RunJPA> findFirstByWorkItemIdAndStatusInAndRiskTierNotNullOrderByRiskTierDescRequestedAtAsc(
            UUID workItemId, Collection<RunStatus> statuses);
}
