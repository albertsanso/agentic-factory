package dev.asf.changedelivery.persistence.changeset;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface ChangeSetRepositoryHelper extends JpaRepository<ChangeSetJPA, UUID> {

    /** Returns 1 if the change set was stored, 0 if the work item has one. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into change_delivery.change_set
                (work_item_id, run_id, repository, base_commit, digest, branch, status, created_at)
            values (:workItemId, :runId, :repository, :baseCommit, :digest, :branch, :status, :createdAt)
            on conflict (work_item_id) do nothing""")
    int insertIfAbsent(
            UUID workItemId,
            UUID runId,
            String repository,
            String baseCommit,
            String digest,
            String branch,
            String status,
            Instant createdAt);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ChangeSetJPA c where c.workItemId = :id")
    Optional<ChangeSetJPA> findByIdForUpdate(UUID id);
}
