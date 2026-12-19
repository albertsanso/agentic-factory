package dev.asf.governance.persistence.riskassessment;

import java.time.Instant;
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
}
