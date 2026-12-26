package dev.asf.agentexecution.persistence.run;

import dev.asf.agentexecution.core.domain.model.FailureCause;
import dev.asf.agentexecution.core.domain.model.RunPurpose;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code agent_execution.run}. */
@Entity
@Table(name = "run", schema = "agent_execution")
class RunJPA {

    @Id
    UUID id;

    @Column(name = "work_item_id", nullable = false)
    UUID workItemId;

    @Column(name = "stage", nullable = false)
    String stage;

    @Column(name = "agent_role", nullable = false)
    String agentRole;

    @Column(name = "agent_version", nullable = false)
    String agentVersion;

    @Column(name = "repository", nullable = false)
    String repository;

    @Column(name = "instructions", nullable = false)
    String instructions;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    RunStatus status;

    @Column(name = "attempt", nullable = false)
    int attempt;

    @Column(name = "lease_until")
    Instant leaseUntil;

    @Column(name = "token_hash")
    String tokenHash;

    @Column(name = "workspace_opened", nullable = false)
    boolean workspaceOpened;

    @Column(name = "claimed_at")
    Instant claimedAt;

    @Column(name = "ended_at")
    Instant endedAt;

    /** The summary of a run that succeeded, or why it failed. */
    @Column(name = "result")
    String result;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_cause")
    FailureCause failureCause;

    /** Whether a failed run asked people. Null in rows that a previous release wrote, which did not tell. */
    @Column(name = "question")
    Boolean question;

    @Column(name = "output")
    String output;

    @Column(name = "risk_tier")
    Integer riskTier;

    @Column(name = "risk_reason")
    String riskReason;

    @Column(name = "trial", nullable = false)
    boolean trial;

    /** Null in rows that the previous release wrote: then {@code trial} says it. */
    @Enumerated(EnumType.STRING)
    @Column(name = "purpose")
    RunPurpose purpose;

    @Column(name = "task")
    String task;

    /** The pinned start of a run of a task; all null for a run of a whole stage. */
    @Column(name = "start_commit")
    String startCommit;

    @Column(name = "start_change")
    UUID startChange;

    @Column(name = "start_sha256")
    String startSha256;

    @Column(name = "start_merge")
    UUID startMerge;

    @Column(name = "start_three_way", nullable = false)
    boolean startThreeWay;

    @Column(name = "replay_of")
    UUID replayOf;

    @Column(name = "requested_by")
    String requestedBy;

    /** Orders the queue. The database sets it, so the domain only reads it. */
    @Column(name = "requested_at", nullable = false, insertable = false, updatable = false)
    Instant requestedAt;
}
