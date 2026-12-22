package dev.asf.changedelivery.rest;

import dev.asf.changedelivery.core.ReviewDetails;
import dev.asf.changedelivery.core.application.findreview.FindReviewQuery;
import dev.asf.changedelivery.core.domain.model.ReviewFinding;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Shows people what the review of a pull request came to. */
@RestController
public class ReviewController {

    private final QueryBus queries;

    public ReviewController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/work-items/{id}/review")
    public ReviewResponse get(@PathVariable UUID id) {
        DomainQueryResponse<ReviewDetails> response = queries.push(new FindReviewQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This work item reviews no pull request");
        }
        var review = response.getResponse();
        var imported = review.imported();
        // Before the reports were assessed, what is known is what the previous review left open.
        var findings = review.findings().isEmpty() ? review.earlier() : review.findings();
        return new ReviewResponse(
                review.state().name(),
                review.repository(),
                review.number(),
                review.url(),
                imported == null ? null : imported.head(),
                review.reviewUrl(),
                review.reason(),
                findings.stream().map(ReviewController::finding).toList());
    }

    private static FindingResponse finding(ReviewFinding f) {
        return new FindingResponse(
                f.id(), f.agentRole(), f.severity(), f.category(), f.path(), f.line(), f.problem(), f.consequence(),
                f.state().name());
    }

    /**
     * {@code commit} is the one that is reviewed, null until the pull request was imported; {@code reviewUrl} is
     * set once the review is posted, {@code reason} only while it failed.
     */
    public record ReviewResponse(
            String status,
            String repository,
            int pullRequest,
            String pullRequestUrl,
            String commit,
            String reviewUrl,
            String reason,
            List<FindingResponse> findings) {}

    /** {@code state} is {@code NEW}, {@code OPEN} from an earlier review, or {@code FIXED}. */
    public record FindingResponse(
            int id,
            String agent,
            String severity,
            String category,
            String path,
            int line,
            String problem,
            String consequence,
            String state) {}
}
