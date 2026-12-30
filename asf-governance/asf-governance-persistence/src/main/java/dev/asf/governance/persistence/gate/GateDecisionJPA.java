package dev.asf.governance.persistence.gate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code governance.gate_decision}. It is only ever read; rows are inserted by a statement. */
@Entity
@Table(name = "gate_decision", schema = "governance")
@IdClass(GateDecisionJPA.Key.class)
class GateDecisionJPA {

    record Key(UUID gateId, String role) implements Serializable {}

    @Id
    @Column(name = "gate_id")
    UUID gateId;

    @Id
    @Column(name = "role")
    String role;

    @Column(name = "approver", nullable = false)
    String approver;

    @Column(name = "approved", nullable = false)
    boolean approved;

    @Column(name = "comment")
    String comment;

    @Column(name = "change_digest", nullable = false)
    String changeDigest;

    @Column(name = "decided_at", nullable = false)
    Instant decidedAt;

    /** What the signature says; null for a decision that was not signed. */
    @Column(name = "meaning")
    String meaning;
}
