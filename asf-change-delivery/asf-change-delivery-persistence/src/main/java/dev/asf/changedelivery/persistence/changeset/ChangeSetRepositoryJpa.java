package dev.asf.changedelivery.persistence.changeset;

import dev.asf.changedelivery.core.domain.model.MergeState;
import tools.jackson.databind.json.JsonMapper;
import java.util.UUID;
import java.util.Collection;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.PullRequestEnd;
import dev.asf.changedelivery.api.DeliveryFailed;
import dev.asf.changedelivery.api.FeedbackKind;
import dev.asf.changedelivery.api.PullRequestClosed;
import dev.asf.changedelivery.api.PullRequestFeedback;
import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.changedelivery.api.PullRequestOpened;
import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestClosedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestFeedbackEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestMergedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestOpenedEvent;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.FeedbackRecord;
import dev.asf.changedelivery.core.domain.model.Follow;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.function.Supplier;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Every method but {@code exclusively} runs in a transaction of its own, also while {@code exclusively} holds
 * its lock: the long delivery then keeps a lock, not a row, and reads see what other calls committed.
 */
@Repository
public class ChangeSetRepositoryJpa implements ChangeSetRepository {

    private final ChangeSetRepositoryHelper changeSets;
    private final Outbox outbox;
    private static final JsonMapper JSON = JsonMapper.shared();

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    ChangeSetRepositoryJpa(
            ChangeSetRepositoryHelper changeSets,
            Outbox outbox,
            JdbcClient jdbc,
            PlatformTransactionManager transactionManager) {
        this.changeSets = changeSets;
        this.outbox = outbox;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<ChangeSet> findOf(String repository, Collection<String> commits, Collection<Integer> numbers) {
        var shas = commits.toArray(String[]::new);
        return jdbc.sql("""
                        select s.work_item_id from change_delivery.change_set s
                        where s.repository = ?
                          and (s.merge_commit = any(?) or s.number = any(?) or exists (
                              select 1 from change_delivery.change_set_factory_commit f
                              where f.work_item_id = s.work_item_id and f.commit_id = any(?)))""")
                .params(repository, shas, numbers.toArray(Integer[]::new), shas)
                .query((rs, _) -> rs.getObject("work_item_id", java.util.UUID.class))
                .list()
                .stream()
                .map(id -> changeSets.findById(id).map(ChangeSetRepositoryJpa::toDomain).orElseThrow())
                .toList();
    }

    /**
     * An advisory lock of the database, held by a transaction that does nothing else. The platform releases it
     * if the process dies.
     */
    @Override
    @Transactional(readOnly = true)
    public Optional<WorkItemId> findByCommit(String commit) {
        return jdbc.sql("""
                        select work_item_id from change_delivery.change_set where merge_commit = ?
                        union
                        select work_item_id from change_delivery.change_set_factory_commit where commit_id = ?
                        limit 1""")
                .params(commit, commit)
                .query((rs, _) -> new WorkItemId(rs.getObject("work_item_id", java.util.UUID.class)))
                .optional();
    }

    @Override
    public <T> T exclusively(WorkItemId workItemId, Supplier<T> work) {
        return transaction.execute(_ -> {
            jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                    .param("key", "change_delivery:" + workItemId)
                    .query()
                    .singleRow();
            return work.get();
        });
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<ChangeSet> find(WorkItemId workItemId) {
        return changeSets.findById(workItemId.value()).map(ChangeSetRepositoryJpa::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ChangeSet insertIfAbsent(ChangeSet changeSet) {
        changeSets.insertIfAbsent(
                changeSet.workItemId().value(),
                changeSet.runId().value(),
                changeSet.repository(),
                changeSet.baseCommit(),
                changeSet.digest(),
                changeSet.branch(),
                changeSet.status().name(),
                changeSet.createdAt());
        return changeSets.findById(changeSet.workItemId().value()).map(ChangeSetRepositoryJpa::toDomain).orElseThrow();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean update(WorkItemId workItemId, Consumer<ChangeSet> change) {
        return update(workItemId, loaded -> {
            change.accept(loaded);
            return true;
        }, () -> {});
    }

    /**
     * The work of {@code alongside} runs in this transaction, because the repositories of the other contexts join
     * the one that is running: if storing the change set fails, it is rolled back with it.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean update(WorkItemId workItemId, Predicate<ChangeSet> change, Runnable alongside) {
        var row = changeSets.findByIdForUpdate(workItemId.value());
        if (row.isEmpty()) {
            return false;
        }
        var jpa = row.get();
        var changeSet = toDomain(jpa);
        if (!change.test(changeSet)) {
            return false;
        }
        alongside.run();
        store(jpa, changeSet);
        changeSet.getEvents().stream().map(ChangeSetRepositoryJpa::published).forEach(outbox::append);
        return true;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<String> repositoriesWithPullRequest(int number) {
        return changeSets.findRepositoriesWithNumber(number);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<WorkItemId> findFollowed() {
        return changeSets.findFollowed().stream().map(WorkItemId::new).toList();
    }

    /** It does not load the change sets, which have three collections each. The IDs are one array. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<PullRequestEnd> ends(Collection<WorkItemId> workItemIds) {
        return jdbc.sql("""
                        select c.work_item_id, c.status, c.url, c.people_committed, c.merged_automatically,
                               exists (select 1 from change_delivery.feedback f
                                       where f.work_item_id = c.work_item_id
                                         and 'REVIEW' = any(string_to_array(f.kinds, ','))) as returned,
                               exists (select 1 from change_delivery.change_set_author a
                                       where a.work_item_id = c.work_item_id) as authors
                        from change_delivery.change_set c
                        where c.work_item_id = any(?)""")
                .param(workItemIds.stream().map(WorkItemId::value).toArray(UUID[]::new))
                .query((rs, _) -> PullRequestEnd.of(
                        new WorkItemId(rs.getObject("work_item_id", UUID.class)),
                        ChangeSetStatus.valueOf(rs.getString("status")),
                        rs.getString("url"),
                        rs.getBoolean("returned"),
                        rs.getObject("people_committed", Boolean.class),
                        rs.getBoolean("authors"),
                        rs.getBoolean("merged_automatically")))
                .list();
    }

    /** What the delivery was created with stays. */
    private static void store(ChangeSetJPA jpa, ChangeSet changeSet) {
        jpa.runId = changeSet.runId().value();
        jpa.baseCommit = changeSet.baseCommit();
        jpa.digest = changeSet.digest();
        jpa.commit = changeSet.commit();
        jpa.number = changeSet.number();
        jpa.url = changeSet.url();
        jpa.status = changeSet.status();
        jpa.reason = changeSet.reason();
        var follow = changeSet.follow();
        jpa.importedHead = follow.importedHead();
        jpa.importedBase = follow.importedBase();
        jpa.importedConflict = follow.importedConflict();
        jpa.lastReviewId = follow.lastReviewId();
        jpa.lastChecksHead = follow.lastChecksHead();
        jpa.lastConflictBase = follow.lastConflictBase();
        jpa.checkedAt = follow.checkedAt();
        jpa.mergeCommit = follow.mergeCommit();
        jpa.peopleCommitted = follow.peopleCommitted();
        jpa.seenHead = follow.seenHead();
        jpa.deliveredHead = follow.deliveredHead();
        jpa.roundAt = follow.roundAt();
        var merging = changeSet.merging();
        jpa.mergeOutlook = merging.outlook() == null ? null : JSON.writeValueAsString(merging.outlook());
        jpa.mergeGrounds = merging.grounds() == null ? null : JSON.writeValueAsString(merging.grounds());
        jpa.mergedAutomatically = merging.automatic();
        jpa.authors.clear();
        jpa.authors.addAll(follow.authors());
        jpa.factoryCommits.clear();
        jpa.factoryCommits.addAll(follow.factoryCommits());
        jpa.feedback.clear();
        follow.feedback().stream().map(ChangeSetRepositoryJpa::row).forEach(jpa.feedback::add);
    }

    private static FeedbackJPA row(FeedbackRecord feedback) {
        var row = new FeedbackJPA();
        row.feedbackId = feedback.id();
        row.kinds = feedback.kinds().stream().map(Enum::name).collect(Collectors.joining(","));
        row.returnedAt = feedback.at();
        row.text = feedback.text();
        row.countsAsRound = feedback.countsAsRound();
        return row;
    }

    private static ChangeSet toDomain(ChangeSetJPA jpa) {
        var follow = new Follow(
                jpa.importedHead,
                jpa.importedBase,
                jpa.importedConflict,
                jpa.authors,
                jpa.factoryCommits,
                jpa.lastReviewId,
                jpa.lastChecksHead,
                jpa.lastConflictBase,
                jpa.checkedAt,
                jpa.mergeCommit,
                jpa.peopleCommitted,
                jpa.roundAt,
                jpa.feedback.stream()
                        .map(row -> new FeedbackRecord(
                                row.feedbackId,
                                Stream.of(row.kinds.split(","))
                                        .map(dev.asf.changedelivery.core.domain.model.FeedbackKind::valueOf)
                                        .toList(),
                                row.returnedAt,
                                row.text,
                                row.countsAsRound))
                        .toList(), jpa.seenHead, jpa.deliveredHead);
        return ChangeSet.createExisting(
                new WorkItemId(jpa.workItemId),
                new RunId(jpa.runId),
                jpa.repository,
                jpa.baseCommit,
                jpa.digest,
                jpa.branch,
                jpa.commit,
                jpa.number,
                jpa.url,
                jpa.status,
                jpa.reason,
                jpa.createdAt,
                follow,
                new MergeState(
                        jpa.mergeOutlook == null
                                ? null
                                : JSON.readValue(jpa.mergeOutlook, MergeState.Outlook.class),
                        jpa.mergeGrounds == null
                                ? null
                                : JSON.readValue(jpa.mergeGrounds, MergeState.Grounds.class),
                        jpa.mergedAutomatically));
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case PullRequestOpenedEvent e -> new PullRequestOpened(e.workItemId(), e.runId(), e.number(), e.url());
            case DeliveryFailedEvent e -> new DeliveryFailed(e.workItemId(), e.runId(), e.reason());
            case PullRequestFeedbackEvent e -> new PullRequestFeedback(
                    e.workItemId(),
                    e.runId(),
                    e.feedbackId(),
                    e.kinds().stream().map(kind -> FeedbackKind.valueOf(kind.name())).toList(),
                    e.text(),
                    e.countsAsRound());
            case PullRequestMergedEvent e -> new PullRequestMerged(
                    e.workItemId(),
                    e.mergeCommit(),
                    e.mergedBy(),
                    e.automatic(),
                    e.grounds() == null
                            ? null
                            : new PullRequestMerged.Grounds(
                                    e.grounds().head(), e.grounds().tier(), e.grounds().policyVersion(),
                                    e.grounds().checks()));
            case PullRequestClosedEvent e -> new PullRequestClosed(e.workItemId());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
