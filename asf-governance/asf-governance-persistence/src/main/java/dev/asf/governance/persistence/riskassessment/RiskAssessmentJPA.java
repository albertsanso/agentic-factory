package dev.asf.governance.persistence.riskassessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code governance.risk_assessment}. */
@Entity
@Table(name = "risk_assessment", schema = "governance")
class RiskAssessmentJPA {

    @Id
    @Column(name = "run_id")
    UUID runId;

    @Column(name = "work_item_id", nullable = false)
    UUID workItemId;

    @Column(name = "assessed_at", nullable = false)
    Instant assessedAt;

    @Column(name = "risk", nullable = false)
    String risk;

    /** Null for a row from before policies had versions, as is {@code requiredRoles}. */
    @Column(name = "policy_version")
    String policyVersion;

    /** Null for a project without one. */
    @Column(name = "risk_class")
    String riskClass;

    @Column(name = "required_roles")
    String requiredRoles;
}
