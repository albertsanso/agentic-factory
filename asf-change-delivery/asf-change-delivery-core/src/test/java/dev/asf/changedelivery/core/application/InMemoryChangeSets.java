package dev.asf.changedelivery.core.application;

import dev.asf.changedelivery.core.PullRequestEnd;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** The row, stored by work item; events of every write are kept as they would be published. */
final class InMemoryChangeSets implements ChangeSetRepository {

    final ConcurrentHashMap<WorkItemId, ChangeSet> rows = new ConcurrentHashMap<>();
    final List<org.albertsanso.commons.event.Event> published = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.concurrent.locks.ReentrantLock exclusive = new java.util.concurrent.locks.ReentrantLock();
    private final WorkItemId only;
    /** Runs after a change was decided and before it is stored, as another process could. */
    Runnable beforeUpdate = () -> {};

    InMemoryChangeSets(WorkItemId only) {
        this.only = only;
    }

    @Override
    public <T> T exclusively(WorkItemId workItemId, Supplier<T> work) {
        exclusive.lock();
        try {
            return work.get();
        } finally {
            exclusive.unlock();
        }
    }

    @Override
    public Optional<ChangeSet> find(WorkItemId workItemId) {
        return Optional.ofNullable(rows.get(workItemId)).map(InMemoryChangeSets::copy);
    }

    @Override
    public Optional<WorkItemId> findByCommit(String commit) {
        return rows.values().stream()
                .filter(row -> commit.equals(row.follow().mergeCommit()) || row.follow().factoryCommits().contains(commit))
                .map(ChangeSet::workItemId)
                .findFirst();
    }

    @Override
    public ChangeSet insertIfAbsent(ChangeSet changeSet) {
        return copy(rows.computeIfAbsent(changeSet.workItemId(), _ -> copy(changeSet)));
    }

    @Override
    public synchronized boolean update(WorkItemId workItemId, Consumer<ChangeSet> change) {
        return update(workItemId, loaded -> {
            change.accept(loaded);
            return true;
        }, () -> {});
    }

    @Override
    public synchronized boolean update(WorkItemId workItemId, Predicate<ChangeSet> change, Runnable alongside) {
        beforeUpdate.run();
        beforeUpdate = () -> {};
        var row = rows.get(workItemId);
        if (row == null) {
            return false;
        }
        var loaded = copy(row);
        if (!change.test(loaded)) {
            return false;
        }
        // The all-or-nothing of the real repository is tested against the database, not here.
        alongside.run();
        published.addAll(loaded.getEvents());
        rows.put(workItemId, copy(loaded));
        return true;
    }

    @Override
    public List<String> repositoriesWithPullRequest(int number) {
        return rows.values().stream()
                .filter(row -> row.number() != null && row.number() == number)
                .map(ChangeSet::repository)
                .distinct()
                .toList();
    }

    @Override
    public List<PullRequestEnd> ends(Collection<WorkItemId> workItemIds) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<WorkItemId> findFollowed() {
        return rows.values().stream().filter(ChangeSet::isFollowed).map(ChangeSet::workItemId).toList();
    }

    ChangeSet stored() {
        return copy(rows.get(only));
    }

    int count() {
        return rows.size();
    }

    /** As loaded from storage: without events. */
    static ChangeSet copy(ChangeSet c) {
        return ChangeSet.createExisting(
                c.workItemId(), c.runId(), c.repository(), c.baseCommit(), c.digest(), c.branch(), c.commit(),
                c.number(), c.url(), c.status(), c.reason(), c.createdAt(), c.follow(), c.merging());
    }

    @Override
    public java.util.List<dev.asf.changedelivery.core.domain.model.ChangeSet> findOf(
            String repository, java.util.Collection<String> commits, java.util.Collection<Integer> numbers) {
        return rows.values().stream()
                .filter(row -> row.repository().equals(repository))
                .filter(row -> row.follow().mergeCommit() != null && commits.contains(row.follow().mergeCommit())
                        || row.number() != null && numbers.contains(row.number())
                        || row.follow().factoryCommits().stream().anyMatch(commits::contains))
                .map(InMemoryChangeSets::copy)
                .toList();
    }
}
