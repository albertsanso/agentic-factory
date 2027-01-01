package dev.asf.changedelivery.persistence.changeset;

import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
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

    @Column(name = "imported_head")
    String importedHead;

    @Column(name = "imported_base")
    String importedBase;

    @Column(name = "imported_conflict", nullable = false)
    boolean importedConflict;

    @Column(name = "last_review_id", nullable = false)
    long lastReviewId;

    @Column(name = "last_checks_head")
    String lastChecksHead;

    @Column(name = "last_conflict_base")
    String lastConflictBase;

    @Column(name = "checked_at")
    Instant checkedAt;

    @Column(name = "merge_commit")
    String mergeCommit;

    @Column(name = "people_committed")
    Boolean peopleCommitted;

    @Column(name = "seen_head")
    String seenHead;

    @Column(name = "delivered_head")
    String deliveredHead;

    @Column(name = "round_at")
    Instant roundAt;

    @Column(name = "merge_outlook")
    String mergeOutlook;

    @Column(name = "merge_grounds")
    String mergeGrounds;

    @Column(name = "merged_automatically")
    Boolean mergedAutomatically;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "change_set_author",
            schema = "change_delivery",
            joinColumns = @JoinColumn(name = "work_item_id"))
    @Column(name = "author")
    Set<String> authors = new LinkedHashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "change_set_factory_commit",
            schema = "change_delivery",
            joinColumns = @JoinColumn(name = "work_item_id"))
    @Column(name = "commit_id")
    Set<String> factoryCommits = new LinkedHashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "feedback", schema = "change_delivery", joinColumns = @JoinColumn(name = "work_item_id"))
    @OrderColumn(name = "position")
    List<FeedbackJPA> feedback = new ArrayList<>();
}
