package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ImportedPullRequest;
import dev.asf.changedelivery.core.domain.model.PullRequestReview;
import dev.asf.changedelivery.core.domain.model.ReviewFinding;
import dev.asf.changedelivery.core.domain.model.ReviewState;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/**
 * What a query answers about a review. {@code imported} is null until the pull request was imported,
 * {@code findings} empty until the reports of the agents were assessed; {@code earlier} is what the previous
 * posted review left open.
 */
public record ReviewDetails(
        WorkItemId workItemId,
        String repository,
        int number,
        String url,
        ReviewState state,
        ImportedPullRequest imported,
        String reviewUrl,
        String reason,
        List<ReviewFinding> earlier,
        List<ReviewFinding> findings) {

    public static ReviewDetails from(PullRequestReview review) {
        return new ReviewDetails(
                review.workItemId(),
                review.repository(),
                review.number(),
                review.url(),
                review.state(),
                review.imported(),
                review.reviewUrl(),
                review.reason(),
                review.earlier(),
                review.findings());
    }
}
