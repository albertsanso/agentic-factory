package dev.asf.governance.persistence.gate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface GateDecisionRepositoryHelper extends JpaRepository<GateDecisionJPA, GateDecisionJPA.Key> {

    /** Keeps the decision that is there: a gate takes one per role. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into governance.gate_decision
                (gate_id, role, approver, approved, comment, change_digest, decided_at, meaning)
            values (:gateId, :role, :approver, :approved, :comment, :changeDigest, :decidedAt, :meaning)
            on conflict (gate_id, role) do nothing""")
    void insert(
            UUID gateId,
            String role,
            String approver,
            boolean approved,
            String comment,
            String changeDigest,
            Instant decidedAt,
            String meaning);

    List<GateDecisionJPA> findByGateIdOrderByDecidedAtAscRoleAsc(UUID gateId);
}
