package dev.asf.workmanagement.persistence.workitem;

import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Formula;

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

    @Column(name = "project", nullable = false)
    String project;

    @Column(name = "workflow_name", nullable = false)
    String workflowName;

    @Column(name = "workflow_version", nullable = false)
    String workflowVersion;

    @Column(name = "description", nullable = false)
    String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    WorkItemStatus status;

    @Column(name = "stage")
    String stage;

    @Column(name = "blocked_reason")
    String blockedReason;

    @Column(name = "run_id")
    UUID runId;

    @Column(name = "due_stage")
    String dueStage;

    @Column(name = "rework_rounds", nullable = false)
    int reworkRounds;

    @Column(name = "awaiting_approval", nullable = false)
    boolean awaitingApproval;

    @Column(name = "delivering", nullable = false)
    boolean delivering;

    @Column(name = "in_review", nullable = false)
    boolean inReview;

    @Column(name = "review_number")
    Integer reviewNumber;

    @Column(name = "review_url")
    String reviewUrl;

    /** When the intent arrived: read from it, never written here. */
    @Formula("(select i.received_at from work_management.intent i where i.id = intent_id)")
    Instant receivedAt;

    /** Eager: {@code find} maps the row after the persistence context is gone. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "work_item_clarification",
            schema = "work_management",
            joinColumns = @JoinColumn(name = "work_item_id"))
    @OrderColumn(name = "position")
    List<ClarificationJPA> clarifications = new ArrayList<>();
}
