package dev.asf.projectworkflow.rest;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.core.ProjectDetails;
import dev.asf.projectworkflow.core.ProjectFindings;
import dev.asf.projectworkflow.core.ProjectProblem;
import dev.asf.projectworkflow.core.ProjectRefusal;
import dev.asf.projectworkflow.core.ProjectsOverview;
import dev.asf.projectworkflow.core.ProposedAutomaticMerge;
import dev.asf.projectworkflow.core.ProposedIterations;
import dev.asf.projectworkflow.core.ProposedProject;
import dev.asf.projectworkflow.core.application.changeproject.ChangeProjectCommand;
import dev.asf.projectworkflow.core.application.checkproject.CheckProjectQuery;
import dev.asf.projectworkflow.core.application.findpeople.FindPeopleQuery;
import dev.asf.projectworkflow.core.application.findproject.FindProjectQuery;
import dev.asf.projectworkflow.core.application.findprojects.FindProjectsQuery;
import dev.asf.projectworkflow.core.application.setupproject.SetUpProjectCommand;
import dev.asf.projectworkflow.core.domain.model.AutomaticMerge;
import dev.asf.projectworkflow.core.domain.model.IterationSettings;
import dev.asf.projectworkflow.core.domain.model.Person;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.math.BigDecimal;
import java.net.URI;
import java.security.Principal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Where people read projects, and operators set them up and change them. */
@RestController
public class ProjectController {

    private final CommandBus commands;
    private final QueryBus queries;

    public ProjectController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** Those that the caller has access to, without the default one, by key. */
    @GetMapping("/projects")
    public ProjectsResponse all(Principal caller) {
        DomainQueryResponse<ProjectsOverview> response = queries.push(new FindProjectsQuery(caller.getName()));
        return ProjectsResponse.of(response.getResponse());
    }

    /** 404 also for one that the caller has no access to. */
    @GetMapping("/projects/{key}")
    public ProjectResponse get(@PathVariable String key, Principal caller) {
        DomainQueryResponse<ProjectDetails> response = queries.push(new FindProjectQuery(key, caller.getName()));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no project '%s'".formatted(key));
        }
        return ProjectResponse.of(response.getResponse());
    }

    @PostMapping("/projects")
    public ResponseEntity<?> setUp(@RequestBody ProjectRequest request, Principal caller) {
        var response = commands.push(new SetUpProjectCommand(request.key(), request.proposed(), caller.getName()));
        return response.isSuccess()
                ? ResponseEntity.created(URI.create("/projects/" + request.key())).body(get(request.key(), caller))
                : refused(response);
    }

    /** All settings at once, for the {@code revision} that the caller has read. */
    @PutMapping("/projects/{key}")
    public ResponseEntity<?> change(@PathVariable String key, @RequestBody ProjectRequest request, Principal caller) {
        if (request.revision() == null) {
            throw badRequest("revision is required");
        }
        if (request.key() != null && !request.key().equals(key)) {
            throw badRequest("The key of a project cannot change");
        }
        var response = commands.push(
                new ChangeProjectCommand(key, request.revision(), request.proposed(), caller.getName()));
        return response.isSuccess() ? ResponseEntity.ok(get(key, caller)) : refused(response);
    }

    /** What would keep these settings from being saved. With a {@code revision}, they are for a project that exists. */
    @PostMapping("/project-checks")
    public ChecksResponse check(@RequestBody ProjectRequest request) {
        DomainQueryResponse<ProjectFindings> response =
                queries.push(new CheckProjectQuery(request.key(), request.revision() != null, request.proposed()));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, ProjectRefusal.unavailable().message());
        }
        return new ChecksResponse(
                ProblemResponse.of(response.getResponse().problems()),
                ProblemResponse.of(response.getResponse().warnings()));
    }

    /** By name, for the forms of the setup. */
    @GetMapping("/people")
    public List<PersonResponse> people() {
        DomainQueryResponse<List<Person>> response = queries.push(new FindPeopleQuery());
        return response.getResponse().stream()
                .map(person -> new PersonResponse(
                        person.name(), person.approverRoles().stream().sorted().toList()))
                .toList();
    }

    private static ResponseEntity<?> refused(DomainCommandResponse response) {
        var refusal = (ProjectRefusal) response.getResponse();
        var status = switch (refusal.reason()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case TAKEN, OUTDATED, ITERATING -> HttpStatus.CONFLICT;
            case UNKNOWN -> HttpStatus.NOT_FOUND;
            case NEEDS_SECURITY -> HttpStatus.FORBIDDEN;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        var problem = ProblemDetail.forStatusAndDetail(status, refusal.message());
        problem.setProperty("problems", ProblemResponse.of(refusal.problems()));
        return ResponseEntity.of(problem).build();
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    /**
     * {@code revision} is null for a new project. {@code approvers} has the members who approve for each role, and
     * {@code approvals} the lowest tier of each role that the project asks for in addition. A budget that is left out
     * follows the default. Without {@code iterations} a project keeps how it iterates, and a new one has continuous flow;
     * without {@code automaticMerge} it keeps what it has about that, and in a new one people merge everything.
     */
    public record ProjectRequest(
            String key,
            Integer revision,
            String name,
            String riskClass,
            String workflow,
            List<String> repositories,
            List<String> members,
            Map<String, List<String>> approvers,
            Map<String, Integer> approvals,
            BigDecimal workItemBudgetUsd,
            BigDecimal runBudgetUsd,
            IterationsBody iterations,
            AutomaticMergeBody automaticMerge) {

        ProposedProject proposed() {
            var approving = new HashMap<String, Set<String>>();
            if (approvers != null) {
                approvers.forEach((role, users) -> approving.put(role, names(users, "approvers")));
            }
            var tiers = approvals == null ? Map.<String, Integer>of() : approvals;
            if (tiers.values().stream().anyMatch(Objects::isNull)) {
                throw badRequest("approvals must have a tier for each role");
            }
            return new ProposedProject(
                    name,
                    riskClass,
                    workflow,
                    names(repositories, "repositories"),
                    names(members, "members"),
                    approving,
                    tiers,
                    workItemBudgetUsd,
                    runBudgetUsd,
                    iterations == null ? null : iterations.proposed(),
                    automaticMerge == null ? null : automaticMerge.proposed());
        }

        private static Set<String> names(List<String> values, String field) {
            if (values == null) {
                return Set.of();
            }
            if (values.stream().anyMatch(Objects::isNull)) {
                throw badRequest(field + " must hold names only");
            }
            return new HashSet<>(values);
        }
    }

    /** {@code mode} is timeboxed, or continuous, which has none of the amounts. */
    public record IterationsBody(
            String mode,
            Integer weeks,
            BigDecimal reviewHours,
            BigDecimal agentBudgetUsd,
            Integer reviewMinutesPerWorkItem,
            BigDecimal costPerWorkItemUsd) {

        ProposedIterations proposed() {
            return new ProposedIterations(
                    mode, weeks, reviewHours, agentBudgetUsd, reviewMinutesPerWorkItem, costPerWorkItemUsd);
        }

        static IterationsBody of(IterationSettings settings) {
            return settings == null
                    ? new IterationsBody(ProposedIterations.CONTINUOUS, null, null, null, null, null)
                    : new IterationsBody(
                            ProposedIterations.TIMEBOXED,
                            settings.weeks(),
                            ProjectResponse.plain(settings.reviewHours()),
                            ProjectResponse.plain(settings.agentBudgetUsd()),
                            settings.reviewMinutesPerWorkItem(),
                            ProjectResponse.plain(settings.costPerWorkItemUsd()));
        }
    }

    /**
     * In a request, {@code enabled} false turns automatic merging off, and otherwise {@code highestTier} is needed and
     * a share that is left out is 100. In a response it is there with {@code enabled} true, or null.
     */
    public record AutomaticMergeBody(Boolean enabled, Integer highestTier, Integer reviewShare) {

        ProposedAutomaticMerge proposed() {
            return new ProposedAutomaticMerge(enabled, highestTier, reviewShare);
        }

        static AutomaticMergeBody of(AutomaticMerge merging) {
            return merging == null
                    ? null
                    : new AutomaticMergeBody(true, merging.highestTier(), merging.reviewShare());
        }
    }

    public record PersonResponse(String name, List<String> approverRoles) {}

    /** {@code step} is basics, template, people or iterations. */
    public record ProblemResponse(String step, String message) {

        static List<ProblemResponse> of(List<ProjectProblem> problems) {
            return problems.stream()
                    .map(problem -> new ProblemResponse(
                            problem.step().name().toLowerCase(Locale.ROOT), problem.message()))
                    .toList();
        }
    }

    /** {@code warnings} keep nobody from saving. */
    public record ChecksResponse(List<ProblemResponse> problems, List<ProblemResponse> warnings) {}

    /** {@code setup} is null for those who set up no projects. */
    public record ProjectsResponse(List<ProjectResponse> projects, SetupResponse setup) {

        static ProjectsResponse of(ProjectsOverview overview) {
            var setup = overview.setup();
            return new ProjectsResponse(
                    overview.projects().stream().map(ProjectResponse::of).toList(),
                    setup == null
                            ? null
                            : new SetupResponse(
                                    setup.withoutProject(),
                                    setup.drafts().stream().map(ProjectKey::value).toList()));
        }
    }

    /**
     * {@code repositoriesWithoutProject} are in the default project, or null if they cannot be asked for at the
     * moment, and {@code drafts} the keys of setups that somebody began.
     */
    public record SetupResponse(List<String> repositoriesWithoutProject, List<String> drafts) {}

    /**
     * {@code required} has every approver role that a change can need, whoever asks for it, with its lowest tier.
     * {@code lacks} says what keeps some work from being approved by now. {@code newerWorkflow} is null if the version
     * is the highest.
     */
    /**
     * The version that the project gets once its iteration is closed. {@code reasons} say what keeps it from that apart
     * from the iteration.
     */
    public record WaitingResponse(String workflow, String publishedBy, List<String> reasons) {}

    public record ProjectResponse(
            String key,
            int revision,
            String name,
            String riskClass,
            String workflow,
            String newerWorkflow,
            List<String> repositories,
            List<String> members,
            Map<String, List<String>> approvers,
            Map<String, Integer> approvals,
            Map<String, Integer> required,
            BigDecimal workItemBudgetUsd,
            BigDecimal runBudgetUsd,
            List<ProblemResponse> lacks,
            List<ProblemResponse> warnings,
            IterationsBody iterations,
            WaitingResponse waiting,
            AutomaticMergeBody automaticMerge) {

        static ProjectResponse of(ProjectDetails project) {
            var settings = project.settings();
            var approvers = new TreeMap<String, List<String>>();
            settings.approvers().forEach((role, users) -> approvers.put(role, List.copyOf(users)));
            return new ProjectResponse(
                    project.key().value(),
                    project.revision(),
                    settings.name(),
                    settings.riskClass(),
                    settings.workflow().toString(),
                    project.newerWorkflow() == null ? null : project.newerWorkflow().toString(),
                    List.copyOf(settings.repositories()),
                    List.copyOf(settings.members()),
                    approvers,
                    levels(settings.approvals()),
                    levels(project.required()),
                    plain(settings.budget().workItemUsd()),
                    plain(settings.budget().runUsd()),
                    ProblemResponse.of(project.lacks()),
                    ProblemResponse.of(project.warnings()),
                    IterationsBody.of(settings.iterations()),
                    project.waiting() == null
                            ? null
                            : new WaitingResponse(
                                    project.waiting().workflow().toString(),
                                    project.waiting().publishedBy(),
                                    project.waiting().reasons()),
                    AutomaticMergeBody.of(settings.automaticMerge()));
        }

        /** 40 and not 4E+1. */
        private static BigDecimal plain(BigDecimal amount) {
            return amount == null ? null : new BigDecimal(amount.toPlainString());
        }
    }

    static Map<String, Integer> levels(Map<String, RiskTier> tiers) {
        var levels = new TreeMap<String, Integer>();
        tiers.forEach((role, tier) -> levels.put(role, tier.level()));
        return levels;
    }
}
