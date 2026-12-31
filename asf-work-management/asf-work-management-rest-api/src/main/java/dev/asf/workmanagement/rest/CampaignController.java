package dev.asf.workmanagement.rest;

import dev.asf.workmanagement.core.CampaignDetails;
import dev.asf.workmanagement.core.CampaignRefusal;
import dev.asf.workmanagement.core.CampaignSummary;
import dev.asf.workmanagement.core.application.changecampaign.ChangeCampaignCommand;
import dev.asf.workmanagement.core.application.choosecampaigntargets.ChooseCampaignTargetsCommand;
import dev.asf.workmanagement.core.application.createcampaign.CreateCampaignCommand;
import dev.asf.workmanagement.core.application.endcampaign.EndCampaignCommand;
import dev.asf.workmanagement.core.application.findcampaign.FindCampaignQuery;
import dev.asf.workmanagement.core.application.findcampaigns.FindCampaignsQuery;
import dev.asf.workmanagement.core.application.leaveoutrepository.LeaveOutRepositoryCommand;
import dev.asf.workmanagement.core.application.resumecampaign.ResumeCampaignCommand;
import dev.asf.workmanagement.core.application.searchcampaign.SearchCampaignCommand;
import dev.asf.workmanagement.core.application.startcampaign.StartCampaignCommand;
import dev.asf.workmanagement.core.application.stopcampaign.StopCampaignCommand;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import dev.asf.workmanagement.core.domain.model.SearchCriterion;
import java.math.BigDecimal;
import java.net.URI;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Maintenance campaigns, for operators; auditors read them. Who may call what is decided by the control plane. Whatever
 * changes a campaign names the {@code revision} that the caller saw, and is refused with 409 for another one.
 */
@RestController
public class CampaignController {

    private final CommandBus commands;
    private final QueryBus queries;

    public CampaignController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/campaigns")
    public List<SummaryResponse> all() {
        DomainQueryResponse<List<CampaignSummary>> response = queries.push(new FindCampaignsQuery());
        return response.getResponse().stream().map(SummaryResponse::of).toList();
    }

    @GetMapping("/campaigns/{id}")
    public ResponseEntity<?> get(@PathVariable UUID id) {
        DomainQueryResponse<CampaignDetails> response = queries.push(new FindCampaignQuery(id));
        return response.isSuccess()
                ? ResponseEntity.ok(CampaignResponse.of(response.getResponse()))
                : refused(new CampaignRefusal(CampaignRefusal.Reason.UNKNOWN, "There is no such campaign"));
    }

    @PostMapping("/campaigns")
    public ResponseEntity<?> create(@RequestBody DescriptionRequest request, Principal caller) {
        return checked(() -> {
            var response = commands.push(new CreateCampaignCommand(request.description(), caller.getName()));
            if (!response.isSuccess()) {
                return refused((CampaignRefusal) response.getResponse());
            }
            var id = (UUID) response.getResponse();
            return ResponseEntity.created(URI.create("/campaigns/" + id)).body(get(id).getBody());
        });
    }

    @PutMapping("/campaigns/{id}")
    public ResponseEntity<?> change(@PathVariable UUID id, @RequestBody DescriptionRequest request) {
        return changed(id, () -> new ChangeCampaignCommand(id, revision(request.revision()), request.description()));
    }

    @PutMapping("/campaigns/{id}/targets")
    public ResponseEntity<?> targets(@PathVariable UUID id, @RequestBody TargetsRequest request) {
        return changed(id, () -> new ChooseCampaignTargetsCommand(
                id, revision(request.revision()), names(request.targets()), names(request.pilot())));
    }

    @PostMapping("/campaigns/{id}/search")
    public ResponseEntity<?> search(@PathVariable UUID id, @RequestBody RevisionRequest request) {
        return changed(id, () -> new SearchCampaignCommand(id, revision(request.revision())));
    }

    @PostMapping("/campaigns/{id}/start")
    public ResponseEntity<?> start(
            @PathVariable UUID id, @RequestBody RevisionRequest request, Principal caller) {
        return changed(id, () -> new StartCampaignCommand(id, revision(request.revision()), caller.getName()));
    }

    @PostMapping("/campaigns/{id}/stop")
    public ResponseEntity<?> stop(
            @PathVariable UUID id, @RequestBody ReasonRequest request, Principal caller) {
        return changed(id, () -> new StopCampaignCommand(
                id, revision(request.revision()), caller.getName(), request.reason()));
    }

    @PostMapping("/campaigns/{id}/resume")
    public ResponseEntity<?> resume(
            @PathVariable UUID id, @RequestBody ReasonRequest request, Principal caller) {
        return changed(id, () -> new ResumeCampaignCommand(
                id, revision(request.revision()), caller.getName(), request.reason()));
    }

    @PostMapping("/campaigns/{id}/end")
    public ResponseEntity<?> end(@PathVariable UUID id, @RequestBody EndRequest request, Principal caller) {
        return changed(id, () -> new EndCampaignCommand(
                id, revision(request.revision()), caller.getName(), Boolean.TRUE.equals(request.cancelWork())));
    }

    @PostMapping("/campaigns/{id}/leave-out")
    public ResponseEntity<?> leaveOut(
            @PathVariable UUID id, @RequestBody LeaveOutRequest request, Principal caller) {
        return changed(id, () -> {
            if (request.repository() == null) {
                throw new IllegalArgumentException("repository is required");
            }
            return new LeaveOutRepositoryCommand(
                    id, revision(request.revision()), request.repository(), caller.getName());
        });
    }

    private ResponseEntity<?> changed(UUID id, Supplier<DomainCommand> command) {
        return checked(() -> {
            var response = commands.push(command.get());
            return response.isSuccess() ? get(id) : refused((CampaignRefusal) response.getResponse());
        });
    }

    private static ResponseEntity<?> checked(Supplier<ResponseEntity<?>> work) {
        try {
            return work.get();
        } catch (IllegalArgumentException e) {
            return refused(new CampaignRefusal(CampaignRefusal.Reason.INVALID, e.getMessage()));
        }
    }

    private static ResponseEntity<?> refused(CampaignRefusal refusal) {
        var status = switch (refusal.reason()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case UNKNOWN -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return ResponseEntity.status(status).body(Map.of("error", refusal.message()));
    }

    private static long revision(Long revision) {
        if (revision == null) {
            throw new IllegalArgumentException("revision is required");
        }
        return revision;
    }

    private static Set<String> names(List<String> names) {
        if (names == null || names.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("targets and pilot are lists of repository names");
        }
        return Set.copyOf(names);
    }

    /** {@code kind} is {@code advisory}, {@code dependency} or {@code text}, and says which fields are read. */
    public record SearchRequest(
            String kind,
            String id,
            String ecosystem,
            String name,
            String version,
            String text,
            List<String> paths) {

        SearchCriterion criterion() {
            return switch (kind == null ? "" : kind) {
                case "advisory" -> new SearchCriterion.Advisory(id);
                case "dependency" -> new SearchCriterion.Dependency(ecosystem, name, version);
                case "text" -> new SearchCriterion.Text(text, paths);
                default -> throw new IllegalArgumentException("search.kind is advisory, dependency or text");
            };
        }

        static SearchRequest of(SearchCriterion criterion) {
            return switch (criterion) {
                case SearchCriterion.Advisory a ->
                    new SearchRequest("advisory", a.id(), null, null, null, null, null);
                case SearchCriterion.Dependency d ->
                    new SearchRequest("dependency", null, d.ecosystem(), d.name(), d.version(), null, null);
                case SearchCriterion.Text t ->
                    new SearchRequest("text", null, null, null, null, t.text(), t.paths());
            };
        }
    }

    /** {@code revision} is that of the campaign that is changed, and null for a new one. */
    public record DescriptionRequest(
            Long revision,
            String title,
            String instructions,
            List<String> criteria,
            SearchRequest search,
            LimitsRequest limits,
            BigDecimal budgetUsd,
            String urgentReason) {

        Campaign.Description description() {
            if (search == null) {
                throw new IllegalArgumentException("search is required");
            }
            if (criteria != null && criteria.stream().anyMatch(java.util.Objects::isNull)) {
                throw new IllegalArgumentException("criteria are texts");
            }
            return new Campaign.Description(
                    title,
                    instructions,
                    criteria,
                    search.criterion(),
                    limits == null
                            ? null
                            : new Campaign.RequestedLimits(
                                    limits.maxOpenPerProject(), limits.maxOpen(), limits.maxFailedPercent()),
                    budgetUsd,
                    urgentReason);
        }
    }

    public record LimitsRequest(Integer maxOpenPerProject, Integer maxOpen, Integer maxFailedPercent) {}

    public record RevisionRequest(Long revision) {}

    public record TargetsRequest(Long revision, List<String> targets, List<String> pilot) {}

    public record ReasonRequest(Long revision, String reason) {}

    public record EndRequest(Long revision, Boolean cancelWork) {}

    public record LeaveOutRequest(Long revision, String repository) {}

    public record SummaryResponse(
            UUID id,
            String title,
            String status,
            String stopCause,
            Instant createdAt,
            int done,
            int open,
            int failed,
            int waiting) {

        static SummaryResponse of(CampaignSummary summary) {
            return new SummaryResponse(
                    summary.id(),
                    summary.title(),
                    summary.status().name(),
                    summary.stopCause() == null ? null : summary.stopCause().name(),
                    summary.createdAt(),
                    summary.done(),
                    summary.open(),
                    summary.failed(),
                    summary.waiting());
        }
    }

    public record Criterion(String id, String text) {}

    public record MatchResponse(String path, String name, String version) {}

    public record PullRequestResponse(int number, String url) {}

    public record RepositoryResponse(
            String name,
            boolean delivers,
            String project,
            String search,
            String searchReason,
            List<MatchResponse> matches,
            boolean moreMatches,
            String vulnerabilityData,
            boolean chosen,
            boolean pilot,
            boolean addedByHand,
            boolean excused,
            String state,
            boolean ownSpecification,
            UUID workItemId,
            String waitingReason,
            String blockedReason,
            PullRequestResponse pullRequest) {

        static RepositoryResponse of(CampaignDetails.Repository repository) {
            return new RepositoryResponse(
                    repository.name(),
                    repository.delivers(),
                    repository.project(),
                    repository.search().name(),
                    repository.searchReason(),
                    repository.matches().stream()
                            .map(m -> new MatchResponse(m.path(), m.name(), m.version()))
                            .toList(),
                    repository.more(),
                    repository.vulnerabilityData(),
                    repository.chosen(),
                    repository.pilot(),
                    repository.byHand(),
                    repository.excused(),
                    repository.state() == null ? null : repository.state().name(),
                    repository.ownSpecification(),
                    repository.workItem() == null ? null : repository.workItem().value(),
                    repository.waitingReason(),
                    repository.blockedReason(),
                    repository.pullRequestNumber() == null || repository.pullRequestUrl() == null
                            ? null
                            : new PullRequestResponse(repository.pullRequestNumber(), repository.pullRequestUrl()));
        }
    }

    public record CampaignResponse(
            UUID id,
            String title,
            String status,
            String stopCause,
            String stopReason,
            long revision,
            String instructions,
            List<Criterion> criteria,
            SearchRequest search,
            CampaignLimits limits,
            BigDecimal budgetUsd,
            String urgentReason,
            String createdBy,
            Instant createdAt,
            String startedBy,
            Instant startedAt,
            BigDecimal costUsd,
            boolean costComplete,
            int failedCounted,
            int endedCounted,
            boolean pilotOver,
            int done,
            int open,
            int failed,
            int waiting,
            List<String> projectsRequiringReason,
            List<RepositoryResponse> repositories) {

        static CampaignResponse of(CampaignDetails details) {
            var summary = details.summary();
            return new CampaignResponse(
                    summary.id(),
                    summary.title(),
                    summary.status().name(),
                    details.stopCause() == null ? null : details.stopCause().name(),
                    details.stopReason(),
                    details.revision(),
                    details.brief().instructions(),
                    details.brief().criteria().stream().map(c -> new Criterion(c.id(), c.text())).toList(),
                    SearchRequest.of(details.criterion()),
                    details.limits(),
                    details.budgetUsd(),
                    details.urgentReason(),
                    details.createdBy(),
                    summary.createdAt(),
                    details.startedBy(),
                    details.startedAt(),
                    details.costUsd(),
                    details.costComplete(),
                    details.failedCounted(),
                    details.endedCounted(),
                    details.pilotOver(),
                    summary.done(),
                    summary.open(),
                    summary.failed(),
                    summary.waiting(),
                    details.urgentProjects(),
                    details.repositories().stream().map(RepositoryResponse::of).toList());
        }
    }
}
