package dev.asf.workmanagement.persistence.workitem;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface WorkItemRepositoryHelper extends JpaRepository<WorkItemJPA, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WorkItemJPA w where w.id = :id")
    Optional<WorkItemJPA> findByIdForUpdate(UUID id);

    @Query("""
            select new dev.asf.workmanagement.persistence.workitem.StatusCount(w.status, count(w))
            from WorkItemJPA w group by w.status""")
    List<StatusCount> countByStatus();
}
