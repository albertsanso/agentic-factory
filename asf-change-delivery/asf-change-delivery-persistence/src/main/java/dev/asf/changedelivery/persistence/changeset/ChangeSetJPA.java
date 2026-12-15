package dev.asf.changedelivery.persistence.changeset;

import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code change_delivery.change_set}. */
@Entity
@Table(name = "change_set", schema = "change_delivery")
class ChangeSetJPA {

    @Id
    @Column(name = "work_item_id")
    UUID workItemId;

    @Column(name = "run_id", nullable = false)
    UUID runId;

    @Column(name = "repository", nullable = false)
    String repository;

    @Column(name = "base_commit")
    String baseCommit;

    @Column(name = "digest")
    String digest;

    @Column(name = "branch", nullable = false)
    String branch;

    @Column(name = "commit_id")
    String commit;

    @Column(name = "number")
    Integer number;

    @Column(name = "url")
    String url;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    ChangeSetStatus status;

    @Column(name = "reason")
    String reason;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;
}
