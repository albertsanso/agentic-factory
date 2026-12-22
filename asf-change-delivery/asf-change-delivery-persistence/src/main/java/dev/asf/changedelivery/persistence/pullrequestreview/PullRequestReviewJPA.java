package dev.asf.changedelivery.persistence.pullrequestreview;

import dev.asf.changedelivery.core.domain.model.ReviewState;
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

/** Row of {@code change_delivery.pull_request_review}. */
@Entity
@Table(name = "pull_request_review", schema = "change_delivery")
class PullRequestReviewJPA {

    @Id
    @Column(name = "work_item_id")
    UUID workItemId;

    @Column(name = "repository", nullable = false)
    String repository;

    @Column(name = "github", nullable = false)
    String github;

    @Column(name = "number", nullable = false)
    int number;

    @Column(name = "url", nullable = false)
    String url;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false)
    ReviewState state;

    @Column(name = "head")
    String head;

    @Column(name = "merge_base")
    String mergeBase;

    @Column(name = "title")
    String title;

    @Column(name = "description")
    String description;

    @Column(name = "author")
    String author;

    @Column(name = "review_url")
    String reviewUrl;

    @Column(name = "reason")
    String reason;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "first_finding_id", nullable = false)
    int firstFindingId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "review_earlier_finding",
            schema = "change_delivery",
            joinColumns = @JoinColumn(name = "work_item_id"))
    @OrderColumn(name = "position")
    List<ReviewFindingJPA> earlier = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "review_finding",
            schema = "change_delivery",
            joinColumns = @JoinColumn(name = "work_item_id"))
    @OrderColumn(name = "position")
    List<ReviewFindingJPA> findings = new ArrayList<>();
}
