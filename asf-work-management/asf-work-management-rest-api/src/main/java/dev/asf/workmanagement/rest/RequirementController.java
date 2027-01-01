package dev.asf.workmanagement.rest;

import dev.asf.workmanagement.core.BacklogView;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.RequirementArrangement;
import dev.asf.workmanagement.core.RequirementDetails;
import dev.asf.workmanagement.core.RequirementSummary;
import dev.asf.workmanagement.core.application.arrangerequirement.ArrangeRequirementCommand;
import dev.asf.workmanagement.core.application.findrequirement.FindRequirementQuery;
import dev.asf.workmanagement.core.application.findrequirements.FindRequirementsQuery;
import dev.asf.workmanagement.core.application.splitrequirement.SplitRequirementCommand;
import dev.asf.workmanagement.core.application.startrequirement.StartRequirementCommand;
import dev.asf.workmanagement.core.application.writerequirement.WriteRequirementCommand;
import dev.asf.workmanagement.core.application.writerequirementversion.WriteRequirementVersionCommand;
import dev.asf.workmanagement.core.domain.model.AcceptanceCriterion;
import dev.asf.workmanagement.core.domain.model.RequirementContent;
import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.RequirementVersion;
import dev.asf.workmanagement.core.domain.model.Slice;
import dev.asf.workmanagement.core.domain.model.Split;
import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** What the product of a project must do. {@code ProjectSeparation} keeps outsiders from all of it. */
@RestController
public class RequirementController {

    private final CommandBus commands;
    private final QueryBus queries;

    public RequirementController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** In the order of the backlog: by priority, those without one last. */
    @GetMapping("/projects/{key}/requirements")
    public ResponseEntity<?> all(@PathVariable String key, Principal caller) {
        DomainQueryResponse<Object> response = queries.push(new FindRequirementsQuery(key, caller.getName()));
        return response.isSuccess()
                ? ResponseEntity.ok(BacklogResponse.of((BacklogView) response.getResponse()))
                : PlanningAnswers.refused(response.getResponse());
    }

    @GetMapping("/projects/{key}/requirements/{number}")
    public ResponseEntity<?> get(@PathVariable String key, @PathVariable int number, Principal caller) {
        DomainQueryResponse<Object> response = queries.push(new FindRequirementQuery(key, number, caller.getName()));
        return response.isSuccess()
                ? ResponseEntity.ok(RequirementResponse.of((RequirementDetails) response.getResponse()))
                : PlanningAnswers.refused(response.getResponse());
    }

    /** The owner is the caller if the request names nobody. */
    @PostMapping("/projects/{key}/requirements")
    public ResponseEntity<?> write(
            @PathVariable String key, @RequestBody NewRequirementRequest request, Principal caller) {
        return PlanningAnswers.checked(() -> {
            var response = commands.push(new WriteRequirementCommand(
                    key,
                    request.requirementLevel(),
                    request.parent(),
                    request.priority(),
                    request.owner() == null ? caller.getName() : request.owner(),
                    content(request.title(), request.description(), request.repository(), request.dependsOn(),
                            request.criteria()),
                    caller.getName()));
            if (!response.isSuccess()) {
                return PlanningAnswers.refused(response.getResponse());
            }
            var number = (Integer) response.getResponse();
            return ResponseEntity.created(URI.create("/projects/%s/requirements/%d".formatted(key, number)))
                    .body(get(key, number, caller).getBody());
        });
    }

    /** Changes only what the request has: {@code priority}, {@code owner} and {@code parent}; null removes one. */
    @PatchMapping("/projects/{key}/requirements/{number}")
    public ResponseEntity<?> arrange(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody Map<String, Object> request,
            Principal caller) {
        return PlanningAnswers.checked(() -> {
            if (!(request.get("revision") instanceof Integer revision)) {
                throw PlanningAnswers.required("revision");
            }
            if (request.containsKey("owner") && !(request.get("owner") instanceof String)) {
                throw PlanningAnswers.required("owner");
            }
            return changed(
                    key,
                    number,
                    caller,
                    new ArrangeRequirementCommand(
                            key,
                            number,
                            revision,
                            new RequirementArrangement(
                                    optional(request, "priority"),
                                    (String) request.get("owner"),
                                    optional(request, "parent")),
                            caller.getName()));
        });
    }

    /** Null if the request does not have the field, and empty if it is null there. */
    private static Optional<Integer> optional(Map<String, Object> request, String field) {
        if (!request.containsKey(field)) {
            return null;
        }
        var value = request.get(field);
        if (value != null && !(value instanceof Integer)) {
            throw PlanningRefusedException.invalid(field + " is a number", field);
        }
        return Optional.ofNullable((Integer) value);
    }

    @PostMapping("/projects/{key}/requirements/{number}/versions")
    public ResponseEntity<?> writeVersion(
            @PathVariable String key,
            @PathVariable int number,
            @RequestBody VersionRequest request,
            Principal caller) {
        return PlanningAnswers.checked(() -> {
            if (request.basedOn() == null) {
                throw PlanningAnswers.required("basedOn");
            }
            return changed(
                    key,
                    number,
                    caller,
                    new WriteRequirementVersionCommand(
                            key,
                            number,
                            request.basedOn(),
                            content(request.title(), request.description(), request.repository(), request.dependsOn(),
                                    request.criteria()),
                            caller.getName()));
        });
    }

    @PutMapping("/projects/{key}/requirements/{number}/versions/{version}/split")
    public ResponseEntity<?> split(
            @PathVariable String key,
            @PathVariable int number,
            @PathVariable int version,
            @RequestBody SplitRequest request,
            Principal caller) {
        return PlanningAnswers.checked(() -> {
            if (request.revision() == null) {
                throw PlanningAnswers.required("revision");
            }
            if (request.slices() == null || request.slices().stream().anyMatch(Objects::isNull)) {
                throw PlanningAnswers.required("slices");
            }
            return changed(
                    key,
                    number,
                    caller,
                    new SplitRequirementCommand(
                            key,
                            number,
                            version,
                            request.revision(),
                            request.slices().stream().map(SliceBody::slice).toList(),
                            caller.getName()));
        });
    }

    /** Only in a project with continuous flow. */
    @PostMapping("/projects/{key}/requirements/{number}/start")
    public ResponseEntity<?> start(
            @PathVariable String key, @PathVariable int number, @RequestBody StartRequest request, Principal caller) {
        return PlanningAnswers.checked(() -> {
            if (request.version() == null) {
                throw PlanningAnswers.required("version");
            }
            return changed(
                    key,
                    number,
                    caller,
                    new StartRequirementCommand(key, number, request.version(), caller.getName()));
        });
    }

    private ResponseEntity<?> changed(String key, int number, Principal caller, DomainCommand command) {
        var response = commands.push(command);
        return response.isSuccess() ? get(key, number, caller) : PlanningAnswers.refused(response.getResponse());
    }

    private static RequirementContent content(
            String title,
            String description,
            String repository,
            List<Integer> dependsOn,
            List<CriterionBody> criteria) {
        if (dependsOn != null && dependsOn.stream().anyMatch(Objects::isNull)) {
            throw PlanningRefusedException.invalid("dependsOn must hold numbers only", "dependsOn");
        }
        if (criteria != null && criteria.stream().anyMatch(Objects::isNull)) {
            throw PlanningRefusedException.invalid("criteria must hold an ID and a text each", "criteria");
        }
        return new RequirementContent(
                title,
                description,
                repository,
                dependsOn,
                criteria == null
                        ? List.of()
                        : criteria.stream()
                                .map(criterion -> new AcceptanceCriterion(criterion.id(), criterion.text()))
                                .toList());
    }

    static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /** {@code level} is epic, feature or story; an epic has no repository and depends on nothing. */
    public record NewRequirementRequest(
            String level,
            Integer parent,
            Integer priority,
            String owner,
            String title,
            String description,
            String repository,
            List<Integer> dependsOn,
            List<CriterionBody> criteria) {

        RequirementLevel requirementLevel() {
            for (var candidate : RequirementLevel.values()) {
                if (lower(candidate).equals(level)) {
                    return candidate;
                }
            }
            throw PlanningRefusedException.invalid("level must be epic, feature or story", "level");
        }
    }

    /** {@code basedOn} is the version that the caller has read. */
    public record VersionRequest(
            Integer basedOn,
            String title,
            String description,
            String repository,
            List<Integer> dependsOn,
            List<CriterionBody> criteria) {}

    public record CriterionBody(String id, String text) {}

    public record SplitRequest(Integer revision, List<SliceBody> slices) {}

    public record StartRequest(Integer version) {}

    /** A work item to be: {@code criteria} that it serves, and those of the same split that it waits for. */
    public record SliceBody(String id, String title, String text, List<String> criteria, List<String> dependsOn) {

        Slice slice() {
            if (criteria != null && criteria.stream().anyMatch(Objects::isNull)
                    || dependsOn != null && dependsOn.stream().anyMatch(Objects::isNull)) {
                throw PlanningRefusedException.invalid("criteria and dependsOn must hold IDs only", id);
            }
            return new Slice(id, title, text, criteria, dependsOn);
        }

        static SliceBody of(Slice slice) {
            return new SliceBody(slice.id(), slice.title(), slice.text(), slice.criteria(), slice.dependsOn());
        }
    }

    /** {@code reason} says why the project has no requirements, or is null. */
    public record BacklogResponse(List<SummaryResponse> requirements, boolean writable, String reason) {

        static BacklogResponse of(BacklogView backlog) {
            return new BacklogResponse(
                    backlog.requirements().stream().map(SummaryResponse::of).toList(),
                    backlog.writable(),
                    backlog.reason());
        }
    }

    /** {@code estimate} is the number of work items, or null while nobody has split it: then it counts as one. */
    public record SummaryResponse(
            int number,
            String level,
            Integer parent,
            String title,
            Integer priority,
            String owner,
            int version,
            String repository,
            Integer estimate,
            String status,
            int criteria,
            int covered) {

        static SummaryResponse of(RequirementSummary summary) {
            return new SummaryResponse(
                    summary.number(),
                    lower(summary.level()),
                    summary.parent(),
                    summary.title(),
                    summary.priority(),
                    summary.owner(),
                    summary.version(),
                    summary.repository(),
                    summary.estimate(),
                    summary.status().name(),
                    summary.criteria(),
                    summary.covered());
        }
    }

    /**
     * {@code criteria} are those of the latest version with what covers them, {@code pieces} what the version in force
     * becomes, and {@code obstacle} why it cannot be started, or null. {@code deploymentsRecorded} is false: that a
     * requirement is delivered says that its change was merged, and not that it runs anywhere.
     */
    public record RequirementResponse(
            SummaryResponse summary,
            int revision,
            List<VersionResponse> versions,
            List<CoverageResponse> criteria,
            List<PieceResponse> pieces,
            List<WorkResponse> work,
            List<SummaryResponse> children,
            List<SummaryResponse> dependencies,
            List<String> actions,
            String obstacle,
            boolean deploymentsRecorded) {

        static RequirementResponse of(RequirementDetails details) {
            return new RequirementResponse(
                    SummaryResponse.of(details.summary()),
                    details.revision(),
                    details.versions().stream().map(VersionResponse::of).toList(),
                    details.criteria().stream()
                            .map(criterion -> new CoverageResponse(
                                    criterion.id(),
                                    criterion.text(),
                                    criterion.covered(),
                                    criterion.tests(),
                                    criterion.servedBy().stream().map(id -> id.value()).toList()))
                            .toList(),
                    details.pieces().stream()
                            .map(PieceResponse::of)
                            .toList(),
                    details.work().stream().map(WorkResponse::of).toList(),
                    details.children().stream().map(SummaryResponse::of).toList(),
                    details.dependencies().stream().map(SummaryResponse::of).toList(),
                    details.actions().stream().sorted().map(Enum::name).toList(),
                    details.obstacle(),
                    details.deploymentsRecorded());
        }
    }

    public record VersionResponse(
            int number,
            String title,
            String description,
            String repository,
            List<Integer> dependsOn,
            List<CriterionBody> criteria,
            SplitResponse split,
            String author,
            Instant writtenAt) {

        static VersionResponse of(RequirementVersion version) {
            var content = version.content();
            return new VersionResponse(
                    version.number(),
                    content.title(),
                    content.description(),
                    content.repository(),
                    content.dependsOn(),
                    content.criteria().stream()
                            .map(criterion -> new CriterionBody(criterion.id(), criterion.text()))
                            .toList(),
                    SplitResponse.of(version.split()),
                    version.author(),
                    version.writtenAt());
        }
    }

    /** {@code author} is null if an agent made it. */
    public record SplitResponse(String author, List<SliceBody> slices) {

        static SplitResponse of(Split split) {
            return split == null
                    ? null
                    : new SplitResponse(split.author(), split.slices().stream().map(SliceBody::of).toList());
        }
    }

    public record CoverageResponse(
            String id, String text, boolean covered, List<String> tests, List<UUID> servedBy) {}

    /** {@code workItem} is null while it has not started, and {@code waitsFor} what must be done before. */
    public record PieceResponse(int version, SliceBody slice, UUID workItem, List<String> waitsFor) {

        static PieceResponse of(RequirementDetails.Piece piece) {
            return new PieceResponse(
                    piece.version(),
                    SliceBody.of(piece.slice()),
                    piece.workItem() == null ? null : piece.workItem().value(),
                    piece.waitsFor());
        }
    }

    /** {@code live} is false once it is done or cancelled; {@code tests} are those that cover its criteria. */
    public record WorkResponse(
            UUID id,
            String title,
            int version,
            String slice,
            List<String> criteria,
            Integer iteration,
            String status,
            boolean live,
            List<String> tests,
            PullRequestResponse pullRequest,
            boolean inProduction,
            String deployedIn) {

        static WorkResponse of(RequirementDetails.Work work) {
            var item = work.item();
            return new WorkResponse(
                    item.id().value(),
                    item.title(),
                    item.link().version(),
                    item.link().slice(),
                    item.link().criteria(),
                    item.link().iteration(),
                    item.status().name(),
                    item.live(),
                    work.tests(),
                    work.pullRequestUrl() == null
                            ? null
                            : new PullRequestResponse(work.pullRequest(), work.pullRequestUrl()),
                    item.inProduction(),
                    item.deployedIn());
        }
    }

    public record PullRequestResponse(Integer number, String url) {}
}
