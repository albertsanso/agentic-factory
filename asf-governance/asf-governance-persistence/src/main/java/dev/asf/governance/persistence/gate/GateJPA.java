package dev.asf.governance.persistence.gate;

import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.model.GateSubject;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code governance.gate}. */
@Entity
@Table(name = "gate", schema = "governance")
class GateJPA {

    @Id
    UUID id;

    @Column(name = "work_item_id", nullable = false)
    UUID workItemId;

    @Column(name = "stage", nullable = false)
    String stage;

    @Column(name = "run_id", nullable = false)
    UUID runId;

    @Column(name = "requester", nullable = false)
    String requester;

    @Column(name = "tier", nullable = false)
    int tier;

    @Column(name = "required_roles", nullable = false)
    String requiredRoles;

    @Enumerated(EnumType.STRING)
    @Column(name = "subject", nullable = false)
    GateSubject subject;

    @Column(name = "change_digest", nullable = false)
    String changeDigest;

    @Column(name = "evidence", nullable = false)
    String evidence;

    @Column(name = "opened_at", nullable = false)
    Instant openedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    GateStatus status;

    @Column(name = "needs_signature", nullable = false)
    boolean needsSignature;
}
