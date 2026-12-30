package dev.asf.changedelivery.rest;

import dev.asf.changedelivery.core.ReleaseApproval;
import dev.asf.changedelivery.core.ReleaseChanges;
import dev.asf.changedelivery.core.ReleaseDetails;
import dev.asf.changedelivery.core.ReleaseDraftDetails;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.application.cancelrelease.CancelReleaseCommand;
import dev.asf.changedelivery.core.application.changerelease.ChangeReleaseCommand;
import dev.asf.changedelivery.core.application.findrelease.FindReleaseQuery;
import dev.asf.changedelivery.core.application.findreleases.FindReleasesQuery;
import dev.asf.changedelivery.core.application.findworkitemrelease.FindWorkItemReleaseQuery;
import dev.asf.changedelivery.core.application.preparerelease.PrepareReleaseCommand;
import dev.asf.changedelivery.core.application.deciderelease.DecideReleaseCommand;
import dev.asf.changedelivery.core.application.findreleaseapprovals.FindReleaseApprovalsQuery;
import dev.asf.changedelivery.core.application.requestreleasedraft.RequestReleaseDraftCommand;
import dev.asf.changedelivery.core.application.statestatement.StateStatementCommand;
import dev.asf.changedelivery.core.application.takereleasedraft.TakeReleaseDraftCommand;
import dev.asf.changedelivery.core.application.submitrelease.SubmitReleaseCommand;
import dev.asf.changedelivery.core.application.takebackrelease.TakeBackReleaseCommand;
import dev.asf.changedelivery.core.application.withdrawstatement.WithdrawStatementCommand;
import dev.asf.changedelivery.core.domain.model.OpenPoint;
import dev.asf.changedelivery.core.domain.model.ReleaseBuild;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.changedelivery.core.domain.model.ReleaseSubmission;
import dev.asf.changedelivery.core.domain.model.Statement;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.platform.kernel.Signatures;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The releases of a project. Who may see and change them is decided before a request comes here: by the rules of the
 * runtime and by the separation of projects.
 */
@RestController
public class ReleaseController {

    private final CommandBus commands;
    private final QueryBus queries;
    private final WorkItemApi workItems;
    private final Signatures signatures;

    public ReleaseController(CommandBus commands, QueryBus queries, WorkItemApi workItems, Signatures signatures) {
        this.signatures = signatures;
        this.commands = commands;
        this.queries = queries;
        this.workItems = workItems;
    }

    @GetMapping("/projects/{key}/releases")
    public ReleasesResponse all(@PathVariable String key) {
        DomainQueryResponse<List<ReleaseDetails>> response = queries.push(new FindReleasesQuery(key));
        if (!response.isSuccess()) {
            throw notFound("There is no such project");
        }
        return new ReleasesResponse(response.getResponse().stream().map(ReleaseResponse::of).toList());
    }

    @GetMapping("/projects/{key}/releases/{number}")
    public ReleaseResponse one(@PathVariable String key, @PathVariable int number) {
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases")
    @ResponseStatus(HttpStatus.CREATED)
    public ReleaseResponse prepare(
            @PathVariable String key, @RequestBody PrepareRequest request, Principal user) {
        DomainCommandResponse response = commands.push(new PrepareReleaseCommand(
                key,
                request.version(),
                request.from() == null ? Map.of() : request.from(),
                request.commits() == null ? Map.of() : request.commits(),
                user.getName()));
        return read(key, (Integer) response.getResponse());
    }

    @PatchMapping("/projects/{key}/releases/{number}")
    public ReleaseResponse change(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody ChangeRequest request,
            Principal user) {
        commands.push(new ChangeReleaseCommand(
                key, number, read(request.revision()), request.commits() == null ? Map.of() : request.commits(),
                request.notes(), false, user.getName()));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/read")
    public ReleaseResponse readAgain(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody ChangeRequest request,
            Principal user) {
        commands.push(new ChangeReleaseCommand(
                key, number, read(request.revision()), request.commits() == null ? Map.of() : request.commits(), null,
                true, user.getName()));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/cancel")
    public ReleaseResponse cancel(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody RevisionRequest request,
            Principal user) {
        commands.push(new CancelReleaseCommand(key, number, read(request.revision()), user.getName()));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/statements")
    public ReleaseResponse state(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody StatementRequest request,
            Principal user) {
        commands.push(new StateStatementCommand(
                key, number, read(request.revision()), request.text(), request.covers(), user.getName()));
        return read(key, number);
    }

    @DeleteMapping("/projects/{key}/releases/{number}/statements/{id}")
    public ReleaseResponse withdraw(
            @PathVariable String key,
            @PathVariable int number,
            @PathVariable String id,
            @RequestParam(required = false) Integer revision,
            Principal user) {
        commands.push(new WithdrawStatementCommand(key, number, read(revision), statementId(id), user.getName()));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/submit")
    public ReleaseResponse submit(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody RevisionRequest request,
            Principal user) {
        commands.push(new SubmitReleaseCommand(key, number, read(request.revision()), user.getName()));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/take-back")
    public ReleaseResponse takeBack(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody RevisionRequest request,
            Principal user) {
        commands.push(new TakeBackReleaseCommand(key, number, read(request.revision()), user.getName()));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/approve")
    public ReleaseResponse approve(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody DecisionRequest request,
            Principal user) {
        return decide(key, number, request, true, user);
    }

    @PostMapping("/projects/{key}/releases/{number}/refuse")
    public ReleaseResponse refuse(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody DecisionRequest request,
            Principal user) {
        return decide(key, number, request, false, user);
    }

    private ReleaseResponse decide(
            String key, int number, DecisionRequest request, boolean approved, Principal user) {
        if (request.role() == null || request.digest() == null) {
            throw ReleaseRefusedException.invalid("A decision names the role and the digest of what was read");
        }
        var signed = false;
        if (request.signature() != null) {
            signed = signatures.redeem(
                    request.signature(), user.getName(), Signatures.release(key, number), request.digest());
            if (!signed) {
                throw ReleaseRefusedException.forbidden(
                        "The signature does not count: it was used, is too old or was made for another decision");
            }
        }
        commands.push(new DecideReleaseCommand(
                key, number, request.digest(), request.role(), approved, request.comment(), user.getName(), signed));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/drafts")
    public ReleaseResponse draft(@PathVariable String key, @PathVariable int number, Principal user) {
        commands.push(new RequestReleaseDraftCommand(key, number, user.getName()));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/drafts/{id}/take")
    public ReleaseResponse take(
            @PathVariable String key,
            @PathVariable int number,
            @PathVariable String id,
            @RequestBody RevisionRequest request,
            Principal user) {
        commands.push(new TakeReleaseDraftCommand(
                key, number, read(request.revision()), draftId(id), user.getName()));
        return read(key, number);
    }

    @GetMapping("/release-approvals")
    public ReleaseApprovalsResponse approvals(Principal user) {
        DomainQueryResponse<List<ReleaseApproval>> response =
                queries.push(new FindReleaseApprovalsQuery(user.getName()));
        return new ReleaseApprovalsResponse(response.getResponse());
    }

    @GetMapping("/work-items/{id}/release")
    public ReleaseResponse ofWorkItem(@PathVariable UUID id) {
        var workItemId = new WorkItemId(id);
        var none = notFound("No release holds this work item");
        var project = workItems.find(workItemId).orElseThrow(() -> none).project();
        DomainQueryResponse<ReleaseDetails> response =
                queries.push(new FindWorkItemReleaseQuery(project, workItemId));
        if (!response.isSuccess()) {
            throw none;
        }
        return ReleaseResponse.of(response.getResponse());
    }

    private ReleaseResponse read(String key, int number) {
        DomainQueryResponse<ReleaseDetails> response = queries.push(new FindReleaseQuery(key, number));
        if (!response.isSuccess()) {
            throw notFound("There is no release " + number);
        }
        return ReleaseResponse.of(response.getResponse());
    }

    /** Answered here, as everything about a release is, so that a hidden project answers as an unknown one. */
    private static UUID statementId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw notFound("There is no such statement");
        }
    }

    private static UUID draftId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw notFound("There is no such draft");
        }
    }

    /** A change that names no revision names none that there is. */
    private static int read(Integer revision) {
        return revision == null ? 0 : revision;
    }

    private static ReleaseRefusedException notFound(String message) {
        return new ReleaseRefusedException(ReleaseRefusedException.Reason.NOT_FOUND, message);
    }

    @ExceptionHandler(ReleaseRefusedException.class)
    ProblemDetail refused(ReleaseRefusedException refused) {
        var status = switch (refused.reason()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case CONFLICT -> HttpStatus.CONFLICT;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
        };
        return ProblemDetail.forStatusAndDetail(status, refused.getMessage());
    }

    /** {@code from} is needed for the first release of a repository, and {@code commits} are the latest if left out. */
    public record PrepareRequest(String version, Map<String, String> from, Map<String, String> commits) {}

    /** {@code revision} is that which was read. What is left out stays as it is. */
    public record ChangeRequest(Integer revision, Map<String, String> commits, String notes) {}

    public record RevisionRequest(Integer revision) {}

    public record StatementRequest(Integer revision, String text, List<String> covers) {}

    /** {@code signature} is the confirmation of a signed approval, and null without one. */
    public record DecisionRequest(String digest, String role, String comment, String signature) {}

    public record ReleaseApprovalsResponse(List<ReleaseApproval> approvals) {}

    public record ReleasesResponse(List<ReleaseResponse> releases) {}

    public record ReleaseResponse(
            int number,
            String version,
            String status,
            int revision,
            String createdBy,
            Instant createdAt,
            boolean reading,
            String notes,
            List<RangeResponse> repositories,
            List<String> leftOut,
            List<Statement> statements,
            List<ReleaseItem> workItems,
            List<OpenPoint> openPoints,
            ReleaseSubmission signOff,
            List<String> missingRoles,
            List<ReleaseSubmission> submissions,
            ReleaseChanges changes,
            String changesText,
            ReleaseDraftDetails draft) {

        static ReleaseResponse of(ReleaseDetails release) {
            return new ReleaseResponse(
                    release.number(), release.version(), release.state().name(), release.revision(),
                    release.createdBy(), release.createdAt(), release.reading(), release.notes(),
                    release.ranges().stream().map(RangeResponse::of).toList(), release.leftOut(), release.statements(),
                    release.items(), release.openPoints(), release.signOff(),
                    release.signOff() == null ? List.of() : release.signOff().missingRoles(),
                    release.submissions(), release.changes(),
                    release.changes() == null ? null : release.changes().text(), release.draft());
        }
    }

    /** {@code commit} and the lists are empty until the repository was read, and {@code problem} says why not. */
    public record RangeResponse(
            String repository,
            String from,
            String requested,
            String commit,
            String problem,
            List<WorkResponse> work,
            List<OutsideResponse> outside,
            List<UUID> unrecorded,
            ReleaseBuild build) {

        static RangeResponse of(ReleaseRange range) {
            var contents = range.contents() == null
                    ? new ReleaseContents(List.of(), List.of(), List.of())
                    : range.contents();
            return new RangeResponse(
                    range.repository(), range.from(), range.requested(), range.head(), range.problem(),
                    contents.work().stream()
                            .map(work -> new WorkResponse(
                                    work.workItemId().value(), work.pullRequest(), work.url(), work.commits()))
                            .toList(),
                    contents.outside().stream()
                            .map(other -> new OutsideResponse(
                                    other.pullRequest(), other.url(), other.title(), other.commit(), other.author(),
                                    other.commits()))
                            .toList(),
                    contents.unrecorded().stream().map(WorkItemId::value).toList(), range.build());
        }
    }

    public record WorkResponse(UUID workItemId, int pullRequest, String pullRequestUrl, List<String> commits) {}

    /** Named by its pull request or, without one, by its commit. */
    public record OutsideResponse(
            Integer pullRequest, String url, String title, String commit, String author, List<String> commits) {}
}
