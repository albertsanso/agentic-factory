package dev.asf.changedelivery.rest;

import dev.asf.changedelivery.core.AuditPackComposer;
import dev.asf.changedelivery.core.AuditPackDetails;
import dev.asf.changedelivery.core.ReleaseApproval;
import dev.asf.changedelivery.core.ReleaseChanges;
import dev.asf.changedelivery.core.ReleaseDetails;
import dev.asf.changedelivery.core.ReleaseDraftDetails;
import dev.asf.changedelivery.core.ReleaseList;
import dev.asf.changedelivery.core.ReleaseRecord;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.application.cancelrelease.CancelReleaseCommand;
import dev.asf.changedelivery.core.application.findauditpack.FindAuditPackQuery;
import dev.asf.changedelivery.core.application.findauditpackfile.FindAuditPackFileQuery;
import dev.asf.changedelivery.core.application.changerelease.ChangeReleaseCommand;
import dev.asf.changedelivery.core.application.findrelease.FindReleaseQuery;
import dev.asf.changedelivery.core.application.findreleases.FindReleasesQuery;
import dev.asf.changedelivery.core.application.findreleaserecord.FindReleaseRecordQuery;
import dev.asf.changedelivery.core.application.preparerelease.PrepareReleaseCommand;
import dev.asf.changedelivery.core.application.deciderelease.DecideReleaseCommand;
import dev.asf.changedelivery.core.application.findreleaseapprovals.FindReleaseApprovalsQuery;
import dev.asf.changedelivery.core.application.requestreleasedraft.RequestReleaseDraftCommand;
import dev.asf.changedelivery.core.application.statestatement.StateStatementCommand;
import dev.asf.changedelivery.core.application.takereleasedraft.TakeReleaseDraftCommand;
import dev.asf.changedelivery.core.application.submitrelease.SubmitReleaseCommand;
import dev.asf.changedelivery.core.application.takebackrelease.TakeBackReleaseCommand;
import dev.asf.changedelivery.core.application.finddeployments.FindDeploymentsQuery;
import dev.asf.changedelivery.core.application.reportdeployment.ReportDeploymentCommand;
import dev.asf.changedelivery.core.ReleaseDeployments;
import dev.asf.changedelivery.core.application.tagrelease.TagReleaseCommand;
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
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpHeaders;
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

    private static final LocalDateTime ENTRY_TIME = LocalDateTime.of(1980, 1, 2, 0, 0);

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
        DomainQueryResponse<ReleaseList> response = queries.push(new FindReleasesQuery(key));
        if (!response.isSuccess()) {
            throw notFound("There is no such project");
        }
        return new ReleasesResponse(
                response.getResponse().releasing(),
                response.getResponse().releases().stream()
                        .map(release -> ReleaseResponse.of(release, null))
                        .toList());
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

    /** Tries the tags that are missing once more, such as after a rule of the repository was changed. */
    @PostMapping("/projects/{key}/releases/{number}/tags")
    public ReleaseResponse tag(@PathVariable String key, @PathVariable int number) {
        commands.push(new TagReleaseCommand(key, number));
        return read(key, number);
    }

    /** For pipelines that the platform does not know. */
    @PostMapping("/projects/{key}/releases/{number}/deployments")
    public ReleaseResponse deployed(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody DeploymentRequest request,
            Principal user) {
        commands.push(new ReportDeploymentCommand(
                key, number, request.repository(), request.environment(), request.deployedAt(), request.url(),
                user.getName()));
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

    /**
     * The files of the pack as a ZIP, one at a time. Nothing is compressed and every time is the same, so that two
     * downloads are the same byte for byte, also after an upgrade.
     */
    @GetMapping("/projects/{key}/releases/{number}/audit-pack")
    public void auditPack(
            @PathVariable String key, @PathVariable int number, Principal user, HttpServletResponse response)
            throws IOException {
        var pack = pack(key, number, user, true);
        response.setContentType("application/zip");
        response.setHeader(
                HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"audit-pack-%s-%d.zip\"".formatted(key, number));
        try (var zip = new ZipOutputStream(response.getOutputStream())) {
            for (var name : pack.files()) {
                var content = file(pack, name);
                var checksum = new CRC32();
                checksum.update(content);
                var entry = new ZipEntry(name);
                entry.setTimeLocal(ENTRY_TIME);
                entry.setMethod(ZipEntry.STORED);
                entry.setSize(content.length);
                entry.setCrc(checksum.getValue());
                zip.putNextEntry(entry);
                zip.write(content);
                zip.closeEntry();
            }
        }
    }

    /** The traceability matrix alone, which everybody with access to the project sees. */
    @GetMapping("/projects/{key}/releases/{number}/traceability")
    public void traceability(
            @PathVariable String key, @PathVariable int number, Principal user, HttpServletResponse response)
            throws IOException {
        var content = file(pack(key, number, user, false), AuditPackComposer.MATRIX);
        response.setContentType("text/csv;charset=UTF-8");
        response.getOutputStream().write(content);
    }

    private AuditPackDetails pack(String key, int number, Principal user, boolean whole) {
        DomainQueryResponse<AuditPackDetails> found =
                queries.push(new FindAuditPackQuery(key, number, user.getName(), whole));
        if (!found.isSuccess()) {
            throw notFound("There is no audit pack of the release " + number);
        }
        return found.getResponse();
    }

    private byte[] file(AuditPackDetails pack, String name) {
        DomainQueryResponse<byte[]> found = queries.push(new FindAuditPackFileQuery(pack.id(), name));
        if (!found.isSuccess()) {
            throw new IllegalStateException("The audit pack %s lost %s".formatted(pack.id(), name));
        }
        return found.getResponse();
    }

    @GetMapping("/release-approvals")
    public ReleaseApprovalsResponse approvals(Principal user) {
        DomainQueryResponse<List<ReleaseApproval>> response =
                queries.push(new FindReleaseApprovalsQuery(user.getName()));
        return new ReleaseApprovalsResponse(response.getResponse());
    }

    @GetMapping("/work-items/{id}/release")
    public WorkItemReleaseResponse ofWorkItem(@PathVariable UUID id) {
        var workItemId = new WorkItemId(id);
        var project = workItems.find(workItemId)
                .orElseThrow(() -> notFound("There is no such work item"))
                .project();
        DomainQueryResponse<ReleaseRecord> response = queries.push(new FindReleaseRecordQuery(project, workItemId));
        var record = response.getResponse();
        return new WorkItemReleaseResponse(
                record.releases(), project, record.number(), record.version(),
                record.state() == null ? null : record.state().name(), record.deployments());
    }

    private ReleaseResponse read(String key, int number) {
        DomainQueryResponse<ReleaseDetails> response = queries.push(new FindReleaseQuery(key, number));
        if (!response.isSuccess()) {
            throw notFound("There is no release " + number);
        }
        DomainQueryResponse<ReleaseDeployments> deployed = queries.push(new FindDeploymentsQuery(key, number));
        return ReleaseResponse.of(response.getResponse(), deployed.getResponse());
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

    public record DeploymentRequest(String repository, String environment, Instant deployedAt, String url) {}

    public record StatementRequest(Integer revision, String text, List<String> covers) {}

    /** {@code signature} is the confirmation of a signed approval, and null without one. */
    public record DecisionRequest(String digest, String role, String comment, String signature) {}

    public record ReleaseApprovalsResponse(List<ReleaseApproval> approvals) {}

    public record ReleasesResponse(boolean releasing, List<ReleaseResponse> releases) {}

    /** {@code releasing} says that the project releases; the rest is null as long as no release holds the work. */
    public record WorkItemReleaseResponse(
            boolean releasing, String project, Integer number, String version, String status,
            List<ReleaseRecord.Deployed> deployments) {}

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
            List<ItemResponse> workItems,
            List<OpenPoint> openPoints,
            ReleaseSubmission signOff,
            List<String> missingRoles,
            List<ReleaseSubmission> submissions,
            ChangesResponse changes,
            String changesText,
            DraftResponse draft,
            List<ReleaseDeployments.Deployed> deployments,
            List<String> awaitingProduction) {

        static ReleaseResponse of(ReleaseDetails release, ReleaseDeployments deployed) {
            return new ReleaseResponse(
                    release.number(), release.version(), release.state().name(), release.revision(),
                    release.createdBy(), release.createdAt(), release.reading(), release.notes(),
                    release.ranges().stream().map(RangeResponse::of).toList(), release.leftOut(), release.statements(),
                    release.items().stream().map(ItemResponse::of).toList(), release.openPoints(), release.signOff(),
                    release.signOff() == null ? List.of() : release.signOff().missingRoles(),
                    release.submissions(), ChangesResponse.of(release.changes()),
                    release.changes() == null ? null : release.changes().text(), DraftResponse.of(release.draft()),
                    deployed == null ? List.of() : deployed.deployments(),
                    deployed == null ? List.of() : deployed.awaiting());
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
            ReleaseBuild build,
            String tag,
            String tagProblem) {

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
                    contents.unrecorded().stream().map(WorkItemId::value).toList(), range.build(), range.tag(),
                    range.tagProblem());
        }
    }

    public record WorkResponse(UUID workItemId, int pullRequest, String pullRequestUrl, List<String> commits) {}

    /** Named by its pull request or, without one, by its commit. */
    public record OutsideResponse(
            Integer pullRequest, String url, String title, String commit, String author, List<String> commits) {}

    public record ItemResponse(
            UUID workItemId,
            String title,
            ReleaseItem.Requirement requirement,
            String urgentReason,
            List<ReleaseItem.Criterion> criteria) {

        static ItemResponse of(ReleaseItem item) {
            return new ItemResponse(
                    item.workItemId().value(), item.title(), item.requirement(), item.urgentReason(), item.criteria());
        }
    }

    public record ChangesResponse(
            List<RequirementChanges> requirements, List<ChangeResponse> other, List<ReleaseChanges.Outside> outside) {

        static ChangesResponse of(ReleaseChanges changes) {
            if (changes == null) {
                return null;
            }
            return new ChangesResponse(
                    changes.requirements().stream()
                            .map(requirement -> new RequirementChanges(
                                    requirement.number(), requirement.title(),
                                    requirement.changes().stream().map(ChangeResponse::of).toList()))
                            .toList(),
                    changes.other().stream().map(ChangeResponse::of).toList(),
                    changes.outside());
        }
    }

    public record RequirementChanges(int number, String title, List<ChangeResponse> changes) {}

    public record ChangeResponse(UUID workItemId, String title, Integer pullRequest) {

        static ChangeResponse of(ReleaseChanges.Change change) {
            return new ChangeResponse(change.workItemId().value(), change.title(), change.pullRequest());
        }
    }

    public record DraftResponse(
            UUID id,
            String status,
            String requestedBy,
            Instant requestedAt,
            String text,
            List<UUID> notMentioned,
            String failure) {

        static DraftResponse of(ReleaseDraftDetails draft) {
            if (draft == null) {
                return null;
            }
            return new DraftResponse(
                    draft.id(), draft.status(), draft.requestedBy(), draft.requestedAt(), draft.text(),
                    draft.notMentioned().stream().map(WorkItemId::value).toList(), draft.failure());
        }
    }
}
