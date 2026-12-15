package dev.asf.changedelivery.rest;

import dev.asf.changedelivery.core.PullRequestDetails;
import dev.asf.changedelivery.core.application.findpullrequest.FindPullRequestQuery;
import dev.asf.platform.kernel.WorkItemId;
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
                details.reason());
    }

    /** {@code number} and {@code url} are null without a pull request; {@code reason} unless delivery failed. */
    public record PullRequestResponse(
            String status, Integer number, String url, String branch, String commit, String reason) {}
}
