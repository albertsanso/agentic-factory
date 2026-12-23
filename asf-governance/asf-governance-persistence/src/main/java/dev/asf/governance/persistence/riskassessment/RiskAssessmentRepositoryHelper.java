package dev.asf.governance.persistence.riskassessment;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface RiskAssessmentRepositoryHelper extends JpaRepository<RiskAssessmentJPA, UUID> {

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into governance.risk_assessment (run_id, work_item_id, assessed_at, risk)
            values (:runId, :workItemId, :assessedAt, :risk)
            on conflict (run_id) do nothing""")
    void insertIfAbsent(UUID runId, UUID workItemId, Instant assessedAt, String risk);

    Optional<RiskAssessmentJPA> findFirstByWorkItemIdOrderByAssessedAtDesc(UUID workItemId);

    @Query(nativeQuery = true, value = """
            select distinct on (work_item_id) *
            from governance.risk_assessment
            where work_item_id in (:workItemIds)
            order by work_item_id, assessed_at desc""")
    List<RiskAssessmentJPA> findLatest(Collection<UUID> workItemIds);
}
