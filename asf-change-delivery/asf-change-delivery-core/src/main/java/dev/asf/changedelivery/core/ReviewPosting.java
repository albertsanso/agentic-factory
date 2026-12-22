package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.AgentReport;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.changedelivery.core.domain.model.ReviewState;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.SourceHost.PullRequestState;
import dev.asf.governance.api.GateRecord;
import dev.asf.governance.api.GateRecords;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Posts the review of a work item on its pull request, once. The caller holds the lock of the work item. A review
 * of the factory that is on the pull request already is adopted, as it was posted before a crash. A failure that
 * repeating cannot fix is recorded as {@code FAILED}; any other exception leaves the event to be retried.
 */
public class ReviewPosting {

    private final ReviewRepository reviews;
    private final DeliveryTargets targets;
    private final WorkItemApi workItems;
    private final StageResults stageResults;
    private final GateRecords gateRecords;
    private final SourceHost host;

    public ReviewPosting(
            ReviewRepository reviews,
            DeliveryTargets targets,
            WorkItemApi workItems,
            StageResults stageResults,
            GateRecords gateRecords,
            SourceHost host) {
        this.reviews = reviews;
        this.targets = targets;
        this.workItems = workItems;
        this.stageResults = stageResults;
        this.gateRecords = gateRecords;
        this.host = host;
    }

    public Optional<PullRequestReview> reviewOf(WorkItemId id) {
        return reviews.find(id);
    }

    public void post(RunId run, WorkItemView workItem, PullRequestReview review) {
        var id = review.workItemId();
        if (review.state() == ReviewState.POSTED) {
            // What was recorded may be lost, or the event came twice: say it again.
            reviews.update(id, stored -> {
                stored.republish(run);
                return true;
            }, () -> {});
            return;
        }
        if (review.state() == ReviewState.WITHDRAWN) {
            return;
        }
        if (workItem.status() == WorkItemStatus.CANCELLED) {
            reviews.update(id, PullRequestReview::withdraw, () -> {});
            return;
        }
        try {
            publish(run, review);
        } catch (DeliveryRefused refused) {
            reviews.update(id, stored -> stored.postingFailed(run, refused.getMessage()), () -> {});
        }
    }

    private void publish(RunId run, PullRequestReview review) {
        var id = review.workItemId();
        var target = targets.find(review.repository())
                .orElseThrow(() -> new DeliveryRefused(
                        "The repository '" + review.repository() + "' is not configured for pull requests."));
        var credential = host.credential(target.github());
        var pullRequest = host.pullRequest(credential, review.github(), review.number());
        if (!pullRequest.open()) {
            var reason = pullRequest.merged() ? "pull request merged" : "pull request closed";
            reviews.update(id, PullRequestReview::withdraw, () -> workItems.closed(id, reason));
            return;
        }
        var reports = stageResults.agentReports(id);
        reviews.update(id, stored -> stored.assess(reports.stream().map(ReviewPosting::of).toList()), () -> {});
        var assessed = reviews.find(id).orElseThrow();
        if (assessed.state() == ReviewState.WITHDRAWN) {
            return;
        }
        var marker = ReviewText.marker(id);
        var own = host.ownLogin();
        var existing = host.reviews(credential, assessed.github(), assessed.number()).stream()
                .filter(posted -> own.equals(posted.login()))
                .filter(posted -> posted.body() != null && posted.body().contains(marker))
                .findFirst();
        var address = existing.isPresent()
                ? Optional.ofNullable(existing.get().url()).orElse(assessed.url())
                : post(credential, assessed, pullRequest, reports);
        reviews.update(id, stored -> stored.posted(run, address), () -> {});
    }

    private String post(
            Credential credential,
            PullRequestReview review,
            PullRequestState pullRequest,
            List<AgentReport> reports) {
        var id = review.workItemId();
        var risk = gateRecords.find(id).map(GateRecord::assessment).orElse(null);
        var checked = reports.stream()
                .map(report -> new ReviewText.Checked(report.agentRole(), report.output()))
                .toList();
        var tests = reports.stream()
                .flatMap(report -> report.suggestedTests().stream())
                .collect(Collectors.toCollection(LinkedHashSet::new))
                .stream()
                .toList();
        Map<String, Set<Integer>> lines = stageResults.of(id)
                .changes()
                .map(CodeChange::patch)
                .map(patch -> DiffLines.of(patch.bytes()))
                .orElse(Map.of());
        var newer = !review.imported().head().equals(pullRequest.head());
        var text = ReviewText.compose(review, risk, checked, tests, lines, newer);
        try {
            return host.postReview(
                    credential, review.github(), review.number(), review.imported().head(), text.body(),
                    text.comments());
        } catch (LinesRefused refused) {
            // One line that the platform does not accept would lose the whole review: all goes into the summary.
            var summary = ReviewText.compose(review, risk, checked, tests, Map.of(), newer);
            return host.postReview(
                    credential, review.github(), review.number(), review.imported().head(), summary.body(), List.of());
        }
    }

    private static PullRequestReview.RoleReport of(AgentReport report) {
        return new PullRequestReview.RoleReport(
                report.agentRole(),
                report.findings().stream()
                        .map(f -> new PullRequestReview.NewFinding(
                                f.severity(), f.category(), f.path(), f.line(), f.problem(), f.consequence()))
                        .toList(),
                report.earlierFindings().stream()
                        .filter(AgentReport.EarlierFinding::fixed)
                        .map(AgentReport.EarlierFinding::id)
                        .collect(Collectors.toSet()));
    }
}
