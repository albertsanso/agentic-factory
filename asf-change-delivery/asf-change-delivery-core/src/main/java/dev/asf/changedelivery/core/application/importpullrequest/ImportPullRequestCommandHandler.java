package dev.asf.changedelivery.core.application.importpullrequest;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.domain.model.ImportedPullRequest;
import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReviewRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.Workspace;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Fetches the pull request and takes its changes against the commit where it parted from its base branch, as of
 * its latest commit. Slow, so it runs outside any workflow. A failure that repeating cannot fix blocks the work
 * item; any other exception leaves the event to be retried.
 */
public class ImportPullRequestCommandHandler extends DomainCommandHandler<ImportPullRequestCommand> {

    private final ReviewRepository reviews;
    private final ChangeSetRepository locks;
    private final DeliveryTargets targets;
    private final WorkItemApi workItems;
    private final RunApi runs;
    private final SourceHost host;
    private final Workspace workspace;

    public ImportPullRequestCommandHandler(
            ReviewRepository reviews,
            ChangeSetRepository locks,
            DeliveryTargets targets,
            WorkItemApi workItems,
            RunApi runs,
            SourceHost host,
            Workspace workspace) {
        this.reviews = reviews;
        this.locks = locks;
        this.targets = targets;
        this.workItems = workItems;
        this.runs = runs;
        this.host = host;
        this.workspace = workspace;
    }

    @Override
    public DomainCommandResponse handle(ImportPullRequestCommand command) {
        var id = command.workItemId();
        var workItem = workItems.find(id).orElse(null);
        if (workItem == null) {
            return DomainCommandResponse.failResponse("Work item not found: " + id);
        }
        // One import at a time per work item.
        locks.exclusively(id, () -> {
            reviews.find(id)
                    .filter(PullRequestReview::awaitsImport)
                    .ifPresent(review -> importOf(review, workItem));
            return null;
        });
        return DomainCommandResponse.successResponse(id);
    }

    private void importOf(PullRequestReview review, WorkItemView workItem) {
        var id = review.workItemId();
        var status = workItem.status();
        if (status == WorkItemStatus.CANCELLED || status == WorkItemStatus.DONE) {
            reviews.update(id, PullRequestReview::withdraw, () -> {});
            return;
        }
        if (status == WorkItemStatus.BLOCKED) {
            // The failure is recorded already; a retry requests the import again.
            return;
        }
        try {
            fetch(review);
        } catch (DeliveryRefused refused) {
            reviews.update(
                    id,
                    stored -> stored.importFailed(refused.getMessage()),
                    () -> workItems.block(id, null, refused.getMessage(), List.of()));
        }
    }

    private void fetch(PullRequestReview review) {
        var id = review.workItemId();
        var target = targets.find(review.repository())
                .orElseThrow(() -> new DeliveryRefused(
                        "The repository '" + review.repository() + "' is not configured for pull requests."));
        var repository = target.github();
        var credential = host.credential(repository);
        var pullRequest = host.pullRequest(credential, repository, review.number());
        if (!pullRequest.open()) {
            var reason = pullRequest.merged() ? "pull request merged" : "pull request closed";
            reviews.update(id, PullRequestReview::withdraw, () -> workItems.closed(id, reason));
            return;
        }
        if (pullRequest.headRepository() == null || !pullRequest.headRepository().equalsIgnoreCase(repository)) {
            throw new DeliveryRefused("Pull requests from forks, or from a repository that is gone, are not reviewed.");
        }
        var head = pullRequest.head();
        var base = host.branchHead(credential, repository, pullRequest.baseBranch());
        var mergeBase = host.mergeBase(credential, repository, base, head);
        var fetched = workspace.importBranch(credential, repository, head, base, mergeBase, false);
        if (fetched.patch().isBlank()) {
            throw new DeliveryRefused("The pull request changes nothing.");
        }
        var change = new CodeChange(fetched.baseCommit(), fetched.patch(), false);
        var imported = new ImportedPullRequest(
                head, fetched.baseCommit(), pullRequest.title(), pullRequest.body(), pullRequest.author());
        // One transaction: the starting point of the runs and the event that starts them come together. A cancel
        // that came in between has withdrawn the review, and then nothing is kept.
        reviews.update(
                id,
                stored -> stored.imported(imported),
                () -> runs.importChange(id, importId(id, head), change));
    }

    private static UUID importId(WorkItemId id, String head) {
        return UUID.nameUUIDFromBytes(("review:" + id + ":" + head).getBytes(StandardCharsets.UTF_8));
    }
}
