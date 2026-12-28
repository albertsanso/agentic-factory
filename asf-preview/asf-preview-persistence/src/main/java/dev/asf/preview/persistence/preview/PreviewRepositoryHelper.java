package dev.asf.preview.persistence.preview;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface PreviewRepositoryHelper extends JpaRepository<PreviewJPA, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PreviewJPA p where p.id = :id")
    Optional<PreviewJPA> findByIdForUpdate(UUID id);

    @Query(nativeQuery = true, value = """
            select id from preview.preview where work_item_id = :workItemId and state in ('STARTING', 'RUNNING')""")
    Optional<UUID> findLiveId(UUID workItemId);

    @Query(nativeQuery = true, value = """
            select id from preview.preview where work_item_id = :workItemId
            order by started_at desc, id limit 1""")
    Optional<UUID> findLatestId(UUID workItemId);
}
