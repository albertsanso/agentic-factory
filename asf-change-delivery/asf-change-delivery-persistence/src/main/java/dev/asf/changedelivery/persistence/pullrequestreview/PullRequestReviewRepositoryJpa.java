package dev.asf.changedelivery.persistence.pullrequestreview;

import dev.asf.changedelivery.api.DeliveryFailed;
import dev.asf.changedelivery.api.PullRequestImported;
import dev.asf.changedelivery.api.ReviewPosted;
import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestImportedEvent;
import dev.asf.changedelivery.core.domain.event.ReviewPostedEvent;
import dev.asf.changedelivery.core.domain.model.ImportedPullRequest;
import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.changedelivery.core.domain.model.ReviewFinding;
import dev.asf.changedelivery.core.domain.model.ReviewState;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class PullRequestReviewRepositoryJpa implements ReviewRepository {

    private final PullRequestReviewRepositoryHelper reviews;
    private final Outbox outbox;
    private final JdbcClient jdbc;

    PullRequestReviewRepositoryJpa(PullRequestReviewRepositoryHelper reviews, Outbox outbox, JdbcClient jdbc) {
        this.reviews = reviews;
        this.outbox = outbox;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<PullRequestReview> find(WorkItemId workItemId) {
        return reviews.findById(workItemId.value()).map(PullRequestReviewRepositoryJpa::toDomain);
    }

    /**
     * Joins the transaction of the caller. An insert that meets one of another transaction waits for it to end,
     * and then stores nothing if that one committed.
     */
    @Override
    @Transactional
    public Optional<WorkItemId> insertUnlessInProgress(PullRequestReview review) {
        var id = review.workItemId().value();
        var inserted = jdbc.sql("""
                        insert into change_delivery.pull_request_review
                            (work_item_id, repository, github, number, url, state, created_at, first_finding_id)
                        values (?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (github, number) where state not in ('POSTED', 'WITHDRAWN') do nothing""")
                .params(
                        id, review.repository(), review.github(), review.number(), review.url(),
                        review.state().name(), Timestamp.from(review.createdAt()), review.firstFindingId())
                .update();
        if (inserted == 0) {
            return inProgress(review.github(), review.number());
        }
        var earlier = review.earlier();
        for (int position = 0; position < earlier.size(); position++) {
            var f = earlier.get(position);
            jdbc.sql("""
                            insert into change_delivery.review_earlier_finding
                                (work_item_id, position, finding_id, agent_role, severity, category, path, line,
                                 problem, consequence, state)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(
                            id, position, f.id(), f.agentRole(), f.severity(), f.category(), f.path(), f.line(),
                            f.problem(), f.consequence(), f.state().name())
                    .update();
        }
        return Optional.empty();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<WorkItemId> findInProgress(String github, int number) {
        return inProgress(github, number);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<PullRequestReview> findLastPosted(String github, int number) {
        return reviews.findFirstByGithubAndNumberAndStateOrderByCreatedAtDesc(github, number, ReviewState.POSTED)
                .map(PullRequestReviewRepositoryJpa::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean update(WorkItemId workItemId, Predicate<PullRequestReview> change, Runnable alongside) {
        var row = reviews.findByIdForUpdate(workItemId.value());
        if (row.isEmpty()) {
            return false;
        }
        var jpa = row.get();
        var review = toDomain(jpa);
        if (!change.test(review)) {
            return false;
        }
        alongside.run();
        store(jpa, review);
        review.getEvents().stream().map(PullRequestReviewRepositoryJpa::published).forEach(outbox::append);
        return true;
    }

    private Optional<WorkItemId> inProgress(String github, int number) {
        return jdbc.sql("""
                        select work_item_id from change_delivery.pull_request_review
                        where github = ? and number = ? and state not in ('POSTED', 'WITHDRAWN')""")
                .params(github, number)
                .query((rs, _) -> new WorkItemId(rs.getObject("work_item_id", UUID.class)))
                .optional();
    }

    /** What the review was requested with stays. */
    private static void store(PullRequestReviewJPA jpa, PullRequestReview review) {
        jpa.state = review.state();
        var imported = review.imported();
        if (imported != null) {
            jpa.head = imported.head();
            jpa.mergeBase = imported.mergeBase();
            jpa.title = imported.title();
            jpa.description = imported.description();
            jpa.author = imported.author();
        }
        jpa.reviewUrl = review.reviewUrl();
        jpa.reason = review.reason();
        jpa.findings.clear();
        review.findings().stream().map(PullRequestReviewRepositoryJpa::row).forEach(jpa.findings::add);
    }

    private static ReviewFindingJPA row(ReviewFinding finding) {
        var row = new ReviewFindingJPA();
        row.findingId = finding.id();
        row.agentRole = finding.agentRole();
        row.severity = finding.severity();
        row.category = finding.category();
        row.path = finding.path();
        row.line = finding.line();
        row.problem = finding.problem();
        row.consequence = finding.consequence();
        row.state = finding.state();
        return row;
    }

    private static List<ReviewFinding> findings(List<ReviewFindingJPA> rows) {
        return rows.stream()
                .map(row -> new ReviewFinding(
                        row.findingId, row.agentRole, row.severity, row.category, row.path, row.line, row.problem,
                        row.consequence, row.state))
                .toList();
    }

    private static PullRequestReview toDomain(PullRequestReviewJPA jpa) {
        return PullRequestReview.createExisting(
                new WorkItemId(jpa.workItemId),
                jpa.repository,
                jpa.github,
                jpa.number,
                jpa.url,
                jpa.state,
                jpa.head == null
                        ? null
                        : new ImportedPullRequest(jpa.head, jpa.mergeBase, jpa.title, jpa.description, jpa.author),
                jpa.reviewUrl,
                jpa.reason,
                jpa.createdAt,
                jpa.firstFindingId,
                findings(jpa.earlier),
                findings(jpa.findings));
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case PullRequestImportedEvent e -> new PullRequestImported(e.workItemId());
            case ReviewPostedEvent e -> new ReviewPosted(e.workItemId(), e.runId(), e.number(), e.url(), e.commit());
            case DeliveryFailedEvent e -> new DeliveryFailed(e.workItemId(), e.runId(), e.reason());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
