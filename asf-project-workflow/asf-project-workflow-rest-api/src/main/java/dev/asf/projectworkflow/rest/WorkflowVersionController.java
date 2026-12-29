package dev.asf.projectworkflow.rest;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.PublishedWorkflow;
import dev.asf.projectworkflow.core.WorkflowRefusal;
import dev.asf.projectworkflow.core.WorkflowVersionDetails;
import dev.asf.projectworkflow.core.application.findworkflowversion.FindWorkflowVersionQuery;
import dev.asf.projectworkflow.core.application.findworkflowversions.FindWorkflowVersionsQuery;
import dev.asf.projectworkflow.core.application.publishworkflowdraft.PublishWorkflowDraftCommand;
import dev.asf.projectworkflow.core.application.retireworkflowversion.RetireWorkflowVersionCommand;
import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Where drafts are published, and where operators and auditors read the versions and operators retire them. */
@RestController
public class WorkflowVersionController {

    private final CommandBus commands;
    private final QueryBus queries;

    public WorkflowVersionController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping("/workflow-drafts/{name}/publish")
    public ResponseEntity<PublishedResponse> publish(
            @PathVariable String name, @RequestBody PublishRequest request, Principal caller) {
        var response = commands.push(
                new PublishWorkflowDraftCommand(
                name, WorkflowDraftController.revision(request.revision()), request.reason(), caller.getName()));
        if (!response.isSuccess()) {
            throw WorkflowDraftController.status((WorkflowRefusal) response.getResponse());
        }
        var published = (PublishedWorkflow) response.getResponse();
        var ref = published.ref();
        return ResponseEntity.created(URI.create("/workflow-versions/" + ref.name() + "/" + ref.version()))
                .body(new PublishedResponse(
                        ref.toString(),
                        published.projects().stream()
                                .map(moved -> new MovedResponse(moved.project(), moved.waits()))
                                .toList()));
    }

    @GetMapping("/workflow-versions")
    public VersionsResponse all() {
        DomainQueryResponse<List<WorkflowVersionDetails>> response = queries.push(new FindWorkflowVersionsQuery());
        return new VersionsResponse(response.getResponse().stream().map(VersionSummary::of).toList());
    }

    @GetMapping("/workflow-versions/{name}/{version}")
    public VersionResponse get(@PathVariable String name, @PathVariable String version) {
        DomainQueryResponse<WorkflowVersionDetails> response =
                queries.push(new FindWorkflowVersionQuery(new WorkflowRef(name, version)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "There is no workflow version %s@%s".formatted(name, version));
        }
        return VersionResponse.of(response.getResponse());
    }

    @PostMapping("/workflow-versions/{name}/{version}/retire")
    public VersionResponse retire(
            @PathVariable String name,
            @PathVariable String version,
            @RequestBody RetireRequest request,
            Principal caller) {
        var response = commands.push(new RetireWorkflowVersionCommand(
                new WorkflowRef(name, version), request.reason(), caller.getName()));
        if (!response.isSuccess()) {
            throw WorkflowDraftController.status((WorkflowRefusal) response.getResponse());
        }
        return get(name, version);
    }

    /** {@code revision} is that of the draft whose check the person saw. */
    public record PublishRequest(Integer revision, String reason) {}

    public record RetireRequest(String reason) {}

    public record PublishedResponse(String version, List<MovedResponse> projects) {}

    /** {@code waits} says that the project gets the version once its iteration is closed. */
    public record MovedResponse(String project, boolean waits) {}

    public record VersionsResponse(List<VersionSummary> versions) {}

    public record VersionSummary(
            String workflow,
            String version,
            String title,
            String origin,
            boolean retired,
            boolean choosable,
            List<String> projects) {

        static VersionSummary of(WorkflowVersionDetails details) {
            return new VersionSummary(
                    details.ref().name(),
                    details.ref().version(),
                    details.description() == null ? null : details.description().title(),
                    details.publication() == null ? "file" : "portal",
                    details.publication() != null && details.publication().retired(),
                    details.refusal() == null,
                    details.projects());
        }
    }

    /**
     * {@code publication} is null for a version from a file, and {@code refusal} is null if projects can choose it.
     * {@code waiting} are the projects that get it once their iteration is closed. {@code stages}, {@code feedbackTo}
     * and {@code iterations} are what a draft that starts from it holds.
     */
    public record VersionResponse(
            String workflow,
            String version,
            String title,
            String use,
            String text,
            String origin,
            PublicationResponse publication,
            String refusal,
            List<String> projects,
            List<String> waiting,
            List<WorkflowDraftController.StageRequest> stages,
            String feedbackTo,
            WorkflowDraftController.IterationsRequest iterations,
            WorkflowDraftController.ReleaseRequest release) {

        static VersionResponse of(WorkflowVersionDetails details) {
            var description = details.description();
            return new VersionResponse(
                    details.ref().name(),
                    details.ref().version(),
                    description == null ? null : description.title(),
                    description == null ? null : description.use(),
                    details.text(),
                    details.publication() == null ? "file" : "portal",
                    PublicationResponse.of(details),
                    details.refusal(),
                    details.projects(),
                    details.waiting(),
                    details.definition().stages().stream()
                            .map(WorkflowDraftController.StageRequest::of)
                            .toList(),
                    details.definition().feedbackTo(),
                    details.definition().iterations() == null
                            ? null
                            : new WorkflowDraftController.IterationsRequest(
                                    details.definition().iterations().required(),
                                    details.definition().iterations().scopeApprovers(),
                                    details.definition().iterations().changeApprovers(),
                                    details.definition().iterations().signature()),
                    WorkflowDraftController.ReleaseRequest.of(details.definition().release()));
        }
    }

    public record PublicationResponse(
            String base,
            String publishedBy,
            Instant publishedAt,
            String reason,
            List<WorkflowDraftController.ChangeResponse> changes,
            List<String> lessControl,
            String retiredBy,
            Instant retiredAt,
            String retireReason) {

        static PublicationResponse of(WorkflowVersionDetails details) {
            var publication = details.publication();
            if (publication == null) {
                return null;
            }
            return new PublicationResponse(
                    publication.base().toString(),
                    publication.publishedBy(),
                    publication.publishedAt(),
                    publication.reason(),
                    publication.difference().changes().stream()
                            .map(change -> new WorkflowDraftController.ChangeResponse(
                                    change.setting(), change.from(), change.to()))
                            .toList(),
                    publication.difference().lessControl(),
                    publication.retiredBy(),
                    publication.retiredAt(),
                    publication.retireReason());
        }
    }
}
