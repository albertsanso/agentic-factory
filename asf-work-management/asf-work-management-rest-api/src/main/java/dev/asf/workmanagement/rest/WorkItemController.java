package dev.asf.workmanagement.rest;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.WorkItemBrief;
import dev.asf.workmanagement.core.application.findworkitembrief.FindWorkItemBriefQuery;
import dev.asf.workmanagement.core.DiagnosisRejection;
import dev.asf.workmanagement.core.application.requestdiagnosis.RequestDiagnosisCommand;
import dev.asf.workmanagement.core.IntentRejection;
import dev.asf.workmanagement.core.IntentRejection.RepositoriesUnavailable;
import dev.asf.workmanagement.core.IntentRejection.UnknownRepository;
import dev.asf.workmanagement.core.IntentRejection.UrgentReasonMissing;
import dev.asf.workmanagement.core.OpenWork;
import dev.asf.workmanagement.core.ReviewRejection;
import dev.asf.workmanagement.core.TestsRejection;
import dev.asf.workmanagement.core.StagePosition;
import dev.asf.workmanagement.core.WorkItemProgress;
import dev.asf.workmanagement.core.WorkItemRejection;
import dev.asf.workmanagement.core.WorkItemRejection.NotAllowed;
import dev.asf.workmanagement.core.WorkItemRejection.NotFound;
import dev.asf.workmanagement.core.application.answerworkitem.AnswerWorkItemCommand;
import dev.asf.workmanagement.core.application.cancelworkitem.CancelWorkItemCommand;
import dev.asf.workmanagement.core.application.findrepositories.FindRepositoriesQuery;
import dev.asf.workmanagement.core.application.findsimilarwork.FindSimilarWorkQuery;
import dev.asf.workmanagement.core.application.findworkitemprogress.FindWorkItemProgressQuery;
import dev.asf.workmanagement.core.application.pauseworkitem.PauseWorkItemCommand;
import dev.asf.workmanagement.core.application.requestreview.RequestReviewCommand;
import dev.asf.workmanagement.core.application.requesttests.RequestTestsCommand;
import dev.asf.workmanagement.core.application.resumeworkitem.ResumeWorkItemCommand;
import dev.asf.workmanagement.core.application.retryworkitem.RetryWorkItemCommand;
import dev.asf.workmanagement.core.application.submitintent.SubmitIntentCommand;
import dev.asf.workmanagement.core.domain.model.Clarification;
import dev.asf.workmanagement.core.domain.model.RequirementLink;
import java.net.URI;
import java.security.Principal;
import java.time.Instant;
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
                new SubmitIntentCommand(
                "api", requester.getName(), request.repository(), request.text(), request.urgentReason()));
        if (!response.isSuccess()) {
            return rejected((IntentRejection) response.getResponse());
        }
        var id = (WorkItemId) response.getResponse();
        return ResponseEntity.accepted().location(URI.create("/work-items/" + id)).body(get(id.value()));
    }

    /**
     * The open work that seems to ask for the same as an intent would, best first. It stores nothing, and is a POST so
     * that the text stays out of addresses and access logs.
     */
    @PostMapping("/intents/similar")
    public ResponseEntity<?> similar(@RequestBody SimilarRequest request, Principal caller) {
        if (isBlank(request.repository()) || isBlank(request.text())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "repository and text are required");
        }
        DomainQueryResponse<Object> response =
                queries.push(new FindSimilarWorkQuery(caller.getName(), request.repository(), request.text()));
        if (!response.isSuccess()) {
            return rejected((IntentRejection) response.getResponse());
        }
        return ResponseEntity.ok(((List<?>) response.getResponse())
                .stream().map(work -> SimilarWorkResponse.of((OpenWork) work)).toList());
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

    /** The diagnosis of the failed build of a person's pull request. */
    @PostMapping("/build-diagnoses")
    public ResponseEntity<?> diagnose(@RequestBody ReviewRequest request, Principal requester) {
        if (isBlank(request.repository()) || request.pullRequest() == null || request.pullRequest() < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "repository and pullRequest, a number above 0, are required");
        }
        var response = commands.push(RequestDiagnosisCommand.ofPullRequest(
                "api", requester.getName(), request.repository(), request.pullRequest()));
        if (!response.isSuccess()) {
            var problem = switch ((DiagnosisRejection) response.getResponse()) {
                case DiagnosisRejection.Invalid(var reason) -> ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST, reason);
                case DiagnosisRejection.Refused(var reason) -> ProblemDetail.forStatusAndDetail(
                        HttpStatus.CONFLICT, reason);
                case DiagnosisRejection.Unavailable() -> ProblemDetail.forStatusAndDetail(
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

    /** The names that {@code repository} of an intent of the caller can have. */
    @GetMapping("/repositories")
    public ResponseEntity<?> repositories(Principal caller) {
        DomainQueryResponse<List<String>> response = queries.push(new FindRepositoriesQuery(caller.getName()));
        if (!response.isSuccess()) {
            return rejected(new RepositoriesUnavailable());
        }
        return ResponseEntity.ok(response.getResponse());
    }

    @GetMapping("/work-items/{id}")
    public WorkItemResponse get(@PathVariable UUID id) {
        DomainQueryResponse<WorkItemProgress> response =
                queries.push(new FindWorkItemProgressQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var progress = response.getResponse();
        var workItem = progress.workItem();
        return new WorkItemResponse(
                id,
                workItem.repository(),
                workItem.project(),
                workItem.description(),
                workItem.status().name(),
                workItem.stage(),
                workItem.blockedReason(),
                workItem.workflow().toString(),
                workItem.delivering(),
                workItem.inReview(),
                workItem.reviewNumber() == null
                        ? null
                        : new ReviewedPullRequest(workItem.reviewNumber(), workItem.reviewUrl()),
                workItem.requester(),
                progress.receivedAt(),
                progress.kind().name(),
                workItem.reworkRounds(),
                workItem.clarifications().stream().map(ClarificationResponse::of).toList(),
                progress.actions().stream().map(Enum::name).toList(),
                progress.stages().stream().map(StageResponse::of).toList(),
                ImplementedRequirement.of(workItem.requirement()),
                workItem.urgentReason(),
                campaign(id),
                workItem.issue() == null
                        ? null
                        : new TrackedIssueReference(workItem.issue().number(), workItem.issue().url()));
    }

    /** The campaign that the work item belongs to, with its title and nothing else of it; null for other work. */
    private CampaignReference campaign(UUID id) {
        DomainQueryResponse<WorkItemBrief> response = queries.push(new FindWorkItemBriefQuery(new WorkItemId(id)));
        return response.isSuccess()
                ? new CampaignReference(
                        response.getResponse().link().campaign(), response.getResponse().brief().brief().title())
                : null;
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
            // A request over HTTP names no question.
            case WorkItemRejection.AnotherQuestion() -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, "The work item asks another question");
            case NotAllowed(var status) -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT, "The work item is %s, so it cannot be %s".formatted(status, action));
        };
        return ResponseEntity.of(problem).build();
    }

    private static ResponseEntity<ProblemDetail> rejected(IntentRejection rejection) {
        var problem = switch (rejection) {
            case UnknownRepository(var name) -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.BAD_REQUEST, "repository: '%s' is not configured".formatted(name));
            case UrgentReasonMissing(var project) -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.BAD_REQUEST,
                    ("urgentReason is required: the project '%s' works in iterations, so say why this work cannot wait "
                                    + "for the next one")
                            .formatted(project));
            case RepositoriesUnavailable() -> ProblemDetail.forStatusAndDetail(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The configured repositories cannot be read at the moment. Try again later.");
        };
        return ResponseEntity.of(problem).build();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * {@code repository} is a name from the configuration of the execution service. {@code urgentReason} says why the
     * work cannot wait for the next iteration: only a project that must work in iterations needs it.
     */
    public record IntentRequest(String repository, String text, String urgentReason) {

        public IntentRequest(String repository, String text) {
            this(repository, text, null);
        }
    }

    public record SimilarRequest(String repository, String text) {}

    /** Open work that seems to ask for the same. {@code stage} is null before the first one. */
    public record SimilarWorkResponse(
            UUID id, String title, String status, String stage, String requester, Instant receivedAt) {

        static SimilarWorkResponse of(OpenWork work) {
            return new SimilarWorkResponse(
                    work.id().value(),
                    work.title(),
                    work.status().name(),
                    work.stage(),
                    work.requester(),
                    work.receivedAt());
        }
    }

    public record AnswerRequest(String answer) {}

    public record ReviewRequest(String repository, Integer pullRequest) {}

    /** {@code path} is inside the repository; {@code notes} may be left out. */
    public record TestsRequest(String repository, String path, String notes) {}

    /** The pull request that a work item reviews. */
    public record ReviewedPullRequest(int number, String url) {}

    /** {@code project} is the key of the project that the work belongs to, for good. */
    public record WorkItemResponse(
            UUID id,
            String repository,
            String project,
            String description,
            String status,
            String stage,
            String blockedReason,
            String workflow,
            boolean delivering,
            boolean inReview,
            ReviewedPullRequest pullRequest,
            String requester,
            Instant receivedAt,
            String kind,
            int reworkRounds,
            List<ClarificationResponse> clarifications,
            List<String> actions,
            List<StageResponse> stages,
            ImplementedRequirement requirement,
            String urgentReason,
            CampaignReference campaign,
            TrackedIssueReference issue) {}

    /** The issue that asked for the work; null for other work. */
    public record TrackedIssueReference(int number, String url) {}

    public record CampaignReference(UUID id, String title) {}

    /** The piece of a requirement of its project that a work item implements; {@code iteration} started it, or is null. */
    public record ImplementedRequirement(
            int number, int version, String slice, List<String> criteria, Integer iteration) {

        static ImplementedRequirement of(RequirementLink link) {
            return link == null
                    ? null
                    : new ImplementedRequirement(
                            link.requirement(), link.version(), link.slice(), link.criteria(), link.iteration());
        }
    }

    /**
     * What a person or the pull request said to the work item. {@code question} is the reason of the block that an
     * answer ended, and empty for the other kinds.
     */
    public record ClarificationResponse(String stage, String kind, String question, String answer) {

        static ClarificationResponse of(Clarification clarification) {
            return new ClarificationResponse(
                    clarification.stage(),
                    clarification.kind().name(),
                    clarification.question(),
                    clarification.answer());
        }
    }

    /** A stage of the workflow version of the work item; {@code approvers} is empty if it has no gate. */
    public record StageResponse(String stage, String state, List<ApproverResponse> approvers, boolean runsTasks) {

        static StageResponse of(StagePosition position) {
            return new StageResponse(
                    position.stage(),
                    position.state().name(),
                    position.approvers().entrySet().stream()
                            .map(entry -> new ApproverResponse(entry.getKey(), entry.getValue().level()))
                            .toList(),
                    position.runsTasks());
        }
    }

    /** {@code role} must approve changes from {@code fromTier} on. */
    public record ApproverResponse(String role, int fromTier) {}
}
