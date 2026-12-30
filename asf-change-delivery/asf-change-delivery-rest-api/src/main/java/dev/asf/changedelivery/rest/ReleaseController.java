package dev.asf.changedelivery.rest;

import dev.asf.changedelivery.core.ReleaseDetails;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.application.cancelrelease.CancelReleaseCommand;
import dev.asf.changedelivery.core.application.changerelease.ChangeReleaseCommand;
import dev.asf.changedelivery.core.application.findrelease.FindReleaseQuery;
import dev.asf.changedelivery.core.application.findreleases.FindReleasesQuery;
import dev.asf.changedelivery.core.application.findworkitemrelease.FindWorkItemReleaseQuery;
import dev.asf.changedelivery.core.application.preparerelease.PrepareReleaseCommand;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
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

    public ReleaseController(CommandBus commands, QueryBus queries, WorkItemApi workItems) {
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
            @PathVariable String key, @PathVariable int number, @RequestBody ChangeRequest request) {
        commands.push(new ChangeReleaseCommand(
                key, number, read(request.revision()), request.commits() == null ? Map.of() : request.commits(),
                request.notes(), false));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/read")
    public ReleaseResponse readAgain(
            @PathVariable String key, @PathVariable int number, @RequestBody ChangeRequest request) {
        commands.push(new ChangeReleaseCommand(
                key, number, read(request.revision()), request.commits() == null ? Map.of() : request.commits(), null,
                true));
        return read(key, number);
    }

    @PostMapping("/projects/{key}/releases/{number}/cancel")
    public ReleaseResponse cancel(
            @PathVariable String key, @PathVariable int number, @RequestBody RevisionRequest request) {
        commands.push(new CancelReleaseCommand(key, number, read(request.revision())));
        return read(key, number);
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
        };
        return ProblemDetail.forStatusAndDetail(status, refused.getMessage());
    }

    /** {@code from} is needed for the first release of a repository, and {@code commits} are the latest if left out. */
    public record PrepareRequest(String version, Map<String, String> from, Map<String, String> commits) {}

    /** {@code revision} is that which was read. What is left out stays as it is. */
    public record ChangeRequest(Integer revision, Map<String, String> commits, String notes) {}

    public record RevisionRequest(Integer revision) {}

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
            List<String> leftOut) {

        static ReleaseResponse of(ReleaseDetails release) {
            return new ReleaseResponse(
                    release.number(), release.version(), release.state().name(), release.revision(),
                    release.createdBy(), release.createdAt(), release.reading(), release.notes(),
                    release.ranges().stream().map(RangeResponse::of).toList(), release.leftOut());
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
            List<UUID> unrecorded) {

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
                    contents.unrecorded().stream().map(WorkItemId::value).toList());
        }
    }

    public record WorkResponse(UUID workItemId, int pullRequest, String pullRequestUrl, List<String> commits) {}

    /** Named by its pull request or, without one, by its commit. */
    public record OutsideResponse(
            Integer pullRequest, String url, String title, String commit, String author, List<String> commits) {}
}
