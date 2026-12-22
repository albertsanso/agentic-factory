package dev.asf.changedelivery.core.application;

import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.changedelivery.core.domain.model.ReviewState;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** The rows of the reviews; events of every write are kept as they would be published. */
final class InMemoryReviews implements ReviewRepository {

    private final Map<WorkItemId, PullRequestReview> rows = new LinkedHashMap<>();
    final List<org.albertsanso.commons.event.Event> published = new ArrayList<>();

    @Override
    public synchronized Optional<PullRequestReview> find(WorkItemId workItemId) {
        return Optional.ofNullable(rows.get(workItemId)).map(InMemoryReviews::copy);
    }

    @Override
    public synchronized Optional<WorkItemId> insertUnlessInProgress(PullRequestReview review) {
        var other = findInProgress(review.github(), review.number());
        if (other.isEmpty()) {
            rows.put(review.workItemId(), copy(review));
        }
        return other;
    }

    @Override
    public synchronized Optional<WorkItemId> findInProgress(String github, int number) {
        return rows.values().stream()
                .filter(row -> row.github().equals(github) && row.number() == number && !row.state().ended())
                .map(PullRequestReview::workItemId)
                .findFirst();
    }

    @Override
    public synchronized Optional<PullRequestReview> findLastPosted(String github, int number) {
        return rows.values().stream()
                .filter(row -> row.github().equals(github) && row.number() == number
                        && row.state() == ReviewState.POSTED)
                .reduce((_, later) -> later)
                .map(InMemoryReviews::copy);
    }

    @Override
    public synchronized boolean update(
            WorkItemId workItemId, Predicate<PullRequestReview> change, Runnable alongside) {
        var row = rows.get(workItemId);
        if (row == null) {
            return false;
        }
        var loaded = copy(row);
        if (!change.test(loaded)) {
            return false;
        }
        alongside.run();
        published.addAll(loaded.getEvents());
        rows.put(workItemId, copy(loaded));
        return true;
    }

    /** As loaded from storage: without events. */
    private static PullRequestReview copy(PullRequestReview r) {
        return PullRequestReview.createExisting(
                r.workItemId(), r.repository(), r.github(), r.number(), r.url(), r.state(), r.imported(),
                r.reviewUrl(), r.reason(), r.createdAt(), r.firstFindingId(), r.earlier(), r.findings());
    }
}
