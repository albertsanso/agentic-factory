package dev.asf.changedelivery.rest;

import dev.asf.changedelivery.core.domain.model.MergeState;
import dev.asf.changedelivery.core.BuildDetails;
import dev.asf.changedelivery.core.PullRequestDetails;
import dev.asf.changedelivery.core.application.findpullrequest.FindPullRequestQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Shows people where the change of a work item went. */
@RestController
public class PullRequestController {

    private final QueryBus queries;

    public PullRequestController(QueryBus queries) {
        this.queries = queries;
    }

    @GetMapping("/work-items/{id}/pull-request")
    public PullRequestResponse get(@PathVariable UUID id) {
        DomainQueryResponse<PullRequestDetails> response = queries.push(new FindPullRequestQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery was not requested for this work item");
        }
        var details = response.getResponse();
        return new PullRequestResponse(
                details.status().name(),
                details.number(),
                details.url(),
                details.branch(),
                details.commit(),
                details.reason(),
                details.mergeCommit(),
                details.checkedAt(),
                details.feedback().stream()
                        .map(feedback -> new FeedbackResponse(
                                feedback.kinds().stream().map(Enum::name).toList(),
                                feedback.at(),
                                feedback.summary(),
                                feedback.countsAsRound()))
                        .toList(),
                details.builds(),
                AutomaticMergeResponse.of(details.merging()));
    }

    /**
     * {@code number} and {@code url} are null without a pull request; {@code reason} unless delivery failed;
     * {@code commit} is the latest head that the factory saw; {@code mergeCommit} is set once people merged it,
     * {@code checkedAt} once the platform was looked at. {@code feedback} is what went back to the agents, and {@code builds}
     * the failed builds of its commits, repeated, flaky or broken.
     */
    public record PullRequestResponse(
            String status,
            Integer number,
            String url,
            String branch,
            String commit,
            String reason,
            String mergeCommit,
            Instant checkedAt,
            List<FeedbackResponse> feedback,
            List<BuildDetails> builds,
            AutomaticMergeResponse automaticMerge) {}

    /**
     * Whether the factory merges the pull request. {@code state} is OFF where people merge, as also after a merge by a
     * person; WAITING for something that may pass by itself, HELD for a person, MERGED by the factory.
     * {@code reasons} are all that the last look found, and {@code grounds} what the factory's request rested on.
     */
    public record AutomaticMergeResponse(String state, List<ReasonResponse> reasons, GroundsResponse grounds) {

        static AutomaticMergeResponse of(MergeState merging) {
            var outlook = merging.outlook();
            var grounds = Boolean.TRUE.equals(merging.automatic()) ? merging.grounds() : null;
            return new AutomaticMergeResponse(
                    outlook == null ? "OFF" : outlook.standing().name(),
                    outlook == null
                            ? List.of()
                            : outlook.holds().stream()
                                    .map(hold -> new ReasonResponse(hold.code(), hold.detail()))
                                    .toList(),
                    grounds == null
                            ? null
                            : new GroundsResponse(
                                    grounds.head(), grounds.tier(), grounds.policyVersion(), grounds.checks()));
        }
    }

    public record ReasonResponse(String code, String detail) {}

    public record GroundsResponse(String head, int tier, String policyVersion, List<String> checks) {}

    /** {@code summary} is the first 500 characters of what the agents were given. */
    public record FeedbackResponse(List<String> kinds, Instant at, String summary, boolean countsAsRound) {}
}
