package dev.asf.channels.persistence.notice;

import dev.asf.channels.core.domain.model.NoticeKind;
import dev.asf.channels.core.domain.model.WorkResult;
import dev.asf.governance.api.BudgetScope;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Row of {@code channels.notice}. The claim of the sweep is no part of it, and only plain SQL writes it. */
@Entity
@Table(name = "notice", schema = "channels")
class NoticeJPA {

    @Id
    @Column(name = "id")
    UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false)
    NoticeKind kind;

    @Column(name = "work_item_id", updatable = false)
    UUID workItemId;

    @Column(name = "release_project", updatable = false)
    String releaseProject;

    @Column(name = "release_number", updatable = false)
    Integer releaseNumber;

    @Column(name = "check_id", updatable = false)
    UUID checkId;

    @Column(name = "gate_id", updatable = false)
    UUID gateId;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", updatable = false)
    WorkResult result;

    @Column(name = "pull_request_url", updatable = false)
    String pullRequestUrl;

    @Column(name = "commit_id", updatable = false)
    String commit;

    @Column(name = "author", updatable = false)
    String author;

    @Enumerated(EnumType.STRING)
    @Column(name = "budget_scope")
    BudgetScope budgetScope;

    @Column(name = "budget_usd")
    BigDecimal budgetUsd;

    @Column(name = "cost_usd")
    BigDecimal costUsd;

    @Column(name = "created_at", nullable = false, updatable = false)
    Instant createdAt;

    @Column(name = "seen_blocked", nullable = false)
    boolean seenBlocked;

    @Column(name = "reminded_at")
    Instant remindedAt;

    @Column(name = "escalated_at")
    Instant escalatedAt;

    @Column(name = "ended", nullable = false)
    boolean ended;

    @Column(name = "settled", nullable = false)
    boolean settled;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "message", schema = "channels", joinColumns = @JoinColumn(name = "notice_id"))
    @OrderBy("createdAt, user, kind")
    List<MessageJPA> messages = new ArrayList<>();
}
