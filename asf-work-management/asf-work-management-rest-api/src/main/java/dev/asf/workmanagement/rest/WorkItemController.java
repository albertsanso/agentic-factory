package dev.asf.workmanagement.rest;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.IntentRejection;
import dev.asf.workmanagement.core.IntentRejection.RepositoriesUnavailable;
import dev.asf.workmanagement.core.IntentRejection.UnknownRepository;
import dev.asf.workmanagement.core.ReviewRejection;
import dev.asf.workmanagement.core.TestsRejection;
import dev.asf.workmanagement.core.WorkItemDetails;
import dev.asf.workmanagement.core.WorkItemRejection;
import dev.asf.workmanagement.core.WorkItemRejection.NotAllowed;
import dev.asf.workmanagement.core.WorkItemRejection.NotFound;
import dev.asf.workmanagement.core.application.answerworkitem.AnswerWorkItemCommand;
import dev.asf.workmanagement.core.application.cancelworkitem.CancelWorkItemCommand;
import dev.asf.workmanagement.core.application.findrepositories.FindRepositoriesQuery;
import dev.asf.workmanagement.core.application.findworkitem.FindWorkItemQuery;
import dev.asf.workmanagement.core.application.pauseworkitem.PauseWorkItemCommand;
import dev.asf.workmanagement.core.application.requestreview.RequestReviewCommand;
import dev.asf.workmanagement.core.application.requesttests.RequestTestsCommand;
import dev.asf.workmanagement.core.application.resumeworkitem.ResumeWorkItemCommand;
import dev.asf.workmanagement.core.application.retryworkitem.RetryWorkItemCommand;
import dev.asf.workmanagement.core.application.submitintent.SubmitIntentCommand;
import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class WorkItemController {

    private final CommandBus commands;
    private final QueryBus queries;

    public WorkItemController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** The requester is the authenticated caller, whatever the request says. */
    @PostMapping("/intents")
    public ResponseEntity<?> submit(@RequestBody IntentRequest request, Principal requester) {
        if (isBlank(request.repository()) || isBlank(request.text())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "repository and text are required");
        }
        var response = commands.push(
                new SubmitIntentCommand("api", requester.getName(), request.repository(), request.text()));
        if (!response.isSuccess()) {
            return rejected((IntentRejection) response.getResponse());
        }
        var id = (WorkItemId) response.getResponse();
        return ResponseEntity.accepted().location(URI.create("/work-items/" + id)).body(get(id.value()));
    }

    /** Nothing but this request starts a review. */
    @PostMapping("/pull-request-reviews")
    public ResponseEntity<?> review(@RequestBody ReviewRequest request, Principal requester) {
        if (isBlank(request.repository()) || request.pullRequest() == null || request.pullRequest() < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "repository and pullRequest, a number above 0, are required");
        }
        var response = commands.push(new RequestReviewCommand(
                "api", requester.getName(), request.repository(), request.pullRequest()));
        if (!response.isSuccess()) {
            var problem = switch ((ReviewRejection) response.getResponse()) {
                case ReviewRejection.Invalid(var reason) -> ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST, reason);
                case ReviewRejection.Refused(var reason) -> ProblemDetail.forStatusAndDetail(
                        HttpStatus.CONFLICT, reason);
                case ReviewRejection.Unavailable() -> ProblemDetail.forStatusAndDetail(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "The pull request cannot be read at the moment. Try again later.");
            };
            return ResponseEntity.of(problem).build();
        }
        var id = (WorkItemId) response.getResponse();
        return ResponseEntity.accepted().location(URI.create("/work-items/" + id)).body(get(id.value()));
    }

    /** Nothing but this request starts work that only writes tests. */
    @PostMapping("/test-generations")
    public ResponseEntity<?> generateTests(@RequestBody TestsRequest request, Principal requester) {
        if (isBlank(request.repository()) || isBlank(request.path())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "repository and path are required");
        }
        var response = commands.push(new RequestTestsCommand(
                "api", requester.getName(), request.repository(), request.path(), request.notes()));
        if (!response.isSuccess()) {
            var problem = switch ((TestsRejection) response.getResponse()) {
                case TestsRejection.Invalid(var reason) -> ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST, reason);
                case TestsRejection.Refused(var reason) -> ProblemDetail.forStatusAndDetail(
                        HttpStatus.CONFLICT, reason);
                case TestsRejection.Unavailable() -> ProblemDetail.forStatusAndDetail(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "The configured repositories cannot be read at the moment. Try again later.");
            };
            return ResponseEntity.of(problem).build();
        }
        var id = (WorkItemId) response.getResponse();
        return ResponseEntity.accepted().location(URI.create("/work-items/" + id)).body(get(id.value()));
    }

    /** The names that {@code repository} of an intent can have. */
    @GetMapping("/repositories")
    public ResponseEntity<?> repositories() {
        DomainQueryResponse<List<String>> response = queries.push(new FindRepositoriesQuery());
        if (!response.isSuccess()) {
            return rejected(new RepositoriesUnavailable());
        }
        return ResponseEntity.ok(response.getResponse());
    }

    @GetMapping("/work-items/{id}")
    public WorkItemResponse get(@PathVariable UUID id) {
        DomainQueryResponse<WorkItemDetails> response = queries.push(new FindWorkItemQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var workItem = response.getResponse();
        return new WorkItemResponse(
                id,
                workItem.repository(),
                workItem.description(),
                workItem.status().name(),
                workItem.stage(),
                workItem.blockedReason(),
                workItem.workflow().toString(),
                workItem.delivering(),
                workItem.inReview(),
                workItem.reviewNumber() == null
                        ? null
                        : new ReviewedPullRequest(workItem.reviewNumber(), workItem.reviewUrl()));
    }

    @PostMapping("/work-items/{id}/answer")
    public ResponseEntity<?> answer(@PathVariable UUID id, @RequestBody AnswerRequest request, Principal caller) {
        if (isBlank(request.answer())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "answer is required");
        }
        return act(id, "answered", new AnswerWorkItemCommand(new WorkItemId(id), request.answer(), caller.getName()));
    }

    @PostMapping("/work-items/{id}/retry")
    public ResponseEntity<?> retry(@PathVariable UUID id, Principal caller) {
        return act(id, "retried", new RetryWorkItemCommand(new WorkItemId(id), caller.getName()));
    }

    @PostMapping("/work-items/{id}/cancel")
    public ResponseEntity<?> cancel(@PathVariable UUID id, Principal caller) {
        return act(id, "cancelled", new CancelWorkItemCommand(new WorkItemId(id), caller.getName()));
    }

    @PostMapping("/work-items/{id}/pause")
    public ResponseEntity<?> pause(@PathVariable UUID id, Principal caller) {
        return act(id, "paused", new PauseWorkItemCommand(new WorkItemId(id), caller.getName()));
    }

    @PostMapping("/work-items/{id}/resume")
    public ResponseEntity<?> resume(@PathVariable UUID id, Principal caller) {
        return act(id, "resumed", new ResumeWorkItemCommand(new WorkItemId(id), caller.getName()));
    }

    private ResponseEntity<?> act(UUID id, String action, DomainCommand command) {
        var response = commands.push(command);
        if (response.isSuccess()) {
            return ResponseEntity.ok(get(id));
        }
        var problem = switch ((WorkItemRejection) response.getResponse()) {
            case NotFound() -> ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
            case NotAllowed(var status) -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, "The work item is %s, so it cannot be %s".formatted(status, action));
        };
        return ResponseEntity.of(problem).build();
    }

    private static ResponseEntity<ProblemDetail> rejected(IntentRejection rejection) {
        var problem = switch (rejection) {
            case UnknownRepository(var name) -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.BAD_REQUEST, "repository: '%s' is not configured".formatted(name));
            case RepositoriesUnavailable() -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The configured repositories cannot be read at the moment. Try again later.");
        };
        return ResponseEntity.of(problem).build();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** {@code repository} is a name from the configuration of the execution service. */
    public record IntentRequest(String repository, String text) {}

    public record AnswerRequest(String answer) {}

    public record ReviewRequest(String repository, Integer pullRequest) {}

    /** {@code path} is inside the repository; {@code notes} may be left out. */
    public record TestsRequest(String repository, String path, String notes) {}

    /** The pull request that a work item reviews. */
    public record ReviewedPullRequest(int number, String url) {}

    public record WorkItemResponse(
            UUID id,
            String repository,
            String description,
            String status,
            String stage,
            String blockedReason,
            String workflow,
            boolean delivering,
            boolean inReview,
            ReviewedPullRequest pullRequest) {}
}
