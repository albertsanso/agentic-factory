package dev.asf.workmanagement.persistence.workitem;

import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** Row of {@code work_management.work_item}. */
@Entity
@Table(name = "work_item", schema = "work_management")
class WorkItemJPA {

    @Id
    UUID id;

    @Column(name = "intent_id", nullable = false)
    UUID intentId;

    @Column(name = "repository", nullable = false)
    String repository;

    @Column(name = "description", nullable = false)
    String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    WorkItemStatus status;

    @Column(name = "stage")
    String stage;

    @Column(name = "blocked_reason")
    String blockedReason;
}
