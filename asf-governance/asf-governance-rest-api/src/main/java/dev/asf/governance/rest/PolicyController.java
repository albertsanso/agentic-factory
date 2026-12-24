package dev.asf.governance.rest;

import dev.asf.governance.core.PolicyActivationDetails;
import dev.asf.governance.core.PolicyComparison;
import dev.asf.governance.core.PolicyDetails;
import dev.asf.governance.core.PolicyRefusal;
import dev.asf.governance.core.PolicyVersions;
import dev.asf.governance.core.application.activatepolicy.ActivatePolicyCommand;
import dev.asf.governance.core.application.findpolicies.FindPoliciesQuery;
import dev.asf.governance.core.application.findpolicy.FindPolicyQuery;
import dev.asf.governance.core.application.findpolicyactivations.FindPolicyActivationsQuery;
import dev.asf.governance.core.application.findpolicycomparison.FindPolicyComparisonQuery;
import dev.asf.governance.core.domain.model.PolicyExample;
import dev.asf.governance.core.domain.model.RiskClass;
import dev.asf.governance.core.domain.model.RiskRule;
import dev.asf.platform.kernel.PathPattern;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.albertsanso.commons.command.CommandBus;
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

/** Where people read the policy versions, compare them and make one the active one. */
@RestController
public class PolicyController {

    private final CommandBus commands;
    private final QueryBus queries;

    public PolicyController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    /** Newest first. */
    @GetMapping("/policies")
    public PoliciesResponse all() {
        DomainQueryResponse<PolicyVersions> response = queries.push(new FindPoliciesQuery());
        var found = response.getResponse();
        return new PoliciesResponse(
                found.active() == null ? null : found.active().toString(),
                found.versions().stream()
                        .map(version -> new VersionResponse(version.version().toString(), version.publishedAt()))
                        .toList());
    }

    @GetMapping("/policies/{version}")
    public PolicyResponse get(@PathVariable String version) {
        DomainQueryResponse<PolicyDetails> response = queries.push(new FindPolicyQuery(version));
        if (!response.isSuccess()) {
            throw unknown(version);
        }
        return PolicyResponse.of(response.getResponse());
    }

    /** How this version would differ from the active one. */
    @GetMapping("/policies/{version}/comparison")
    public ComparisonResponse compare(@PathVariable String version, Principal caller) {
        DomainQueryResponse<PolicyComparison> response =
                queries.push(new FindPolicyComparisonQuery(version, caller.getName()));
        if (!response.isSuccess()) {
            throw unknown(version);
        }
        return ComparisonResponse.of(response.getResponse());
    }

    /** Newest first. */
    @GetMapping("/policy-activations")
    public List<ActivationResponse> activations() {
        DomainQueryResponse<List<PolicyActivationDetails>> response =
                queries.push(new FindPolicyActivationsQuery());
        return response.getResponse().stream().map(ActivationResponse::of).toList();
    }

    /** Answers with the activations after it, newest first. */
    @PostMapping("/policy-activations")
    public ResponseEntity<?> activate(@RequestBody ActivationRequest request, Principal caller) {
        require(request.version(), "version");
        require(request.against(), "against");
        require(request.reason(), "reason");
        var response = commands.push(new ActivatePolicyCommand(
                request.version(), request.against(), request.reason(), caller.getName()));
        if (response.isSuccess()) {
            return ResponseEntity.ok(activations());
        }
        var refusal = (PolicyRefusal) response.getResponse();
        var status = switch (refusal.rejection()) {
            case NOT_A_SECURITY_APPROVER -> HttpStatus.FORBIDDEN;
            case NO_REASON -> HttpStatus.BAD_REQUEST;
            case UNKNOWN_VERSION -> HttpStatus.NOT_FOUND;
            case NOT_THE_ACTIVE_VERSION, ALREADY_ACTIVE, MANDATORY_RULE_BROKEN, CLASS_IN_USE_MISSING -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, refusal.message()))
                .build();
    }

    private static ResponseStatusException unknown(String version) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, "There is no published policy version '%s'".formatted(version));
    }

    private static void require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, name + " is required");
        }
    }

    /** {@code against} is the active version that the caller compared with. */
    public record ActivationRequest(String version, String against, String reason) {}

    public record PoliciesResponse(String active, List<VersionResponse> versions) {}

    public record VersionResponse(String version, Instant publishedAt) {}

    /** {@code previous} is null for the first activation, by {@code system}. */
    public record ActivationResponse(
            String version, String previous, String actor, Instant activatedAt, String reason) {

        static ActivationResponse of(PolicyActivationDetails activation) {
            return new ActivationResponse(
                    activation.version(),
                    activation.previous(),
                    activation.actor(),
                    activation.activatedAt(),
                    activation.reason());
        }
    }

    /**
     * {@code approvals} has the lowest tier from which each role must approve. {@code mandatoryPaths} are the patterns
     * that every version must have in a rule of tier 3. {@code riskClasses} are those that a project can have; empty if
     * the version defines none.
     */
    public record PolicyResponse(
            String version,
            boolean active,
            Instant publishedAt,
            int defaultTier,
            LargeChangeResponse largeChange,
            List<RuleResponse> rules,
            Map<String, Integer> approvals,
            List<RiskClassResponse> riskClasses,
            List<ExampleResponse> examples,
            List<String> mandatoryPaths) {

        static PolicyResponse of(PolicyDetails details) {
            var policy = details.policy();
            var rules = policy.rules();
            return new PolicyResponse(
                    policy.version().toString(),
                    details.active(),
                    details.publishedAt(),
                    rules.defaultTier().level(),
                    new LargeChangeResponse(
                            rules.largeChange().lines(), rules.largeChange().tier().level()),
                    rules.rules().stream().map(RuleResponse::of).toList(),
                    levels(policy.approvals()),
                    policy.classes().stream().map(RiskClassResponse::of).toList(),
                    policy.examples().stream().map(ExampleResponse::of).toList(),
                    details.mandatoryPaths());
        }
    }

    private static Map<String, Integer> levels(Map<String, RiskTier> approvals) {
        var levels = new TreeMap<String, Integer>();
        approvals.forEach((role, tier) -> levels.put(role, tier.level()));
        return levels;
    }

    /**
     * What a class demands besides what every change needs: approvals, a specification that the requester approved, and
     * checks of the factory.
     */
    public record RiskClassResponse(
            String name, Map<String, Integer> approvals, boolean specification, List<String> checks) {

        static RiskClassResponse of(RiskClass riskClass) {
            return new RiskClassResponse(
                    riskClass.name(),
                    levels(riskClass.approvals()),
                    riskClass.specification(),
                    riskClass.checks().stream().sorted().map(QualityCheck::label).toList());
        }
    }

    public record LargeChangeResponse(int lines, int tier) {}

    public record RuleResponse(String name, int tier, List<String> paths) {

        static RuleResponse of(RiskRule rule) {
            return new RuleResponse(
                    rule.name(),
                    rule.tier().level(),
                    rule.paths().stream().map(PathPattern::text).toList());
        }
    }

    /** {@code riskClass} is null for an example of a project without one. */
    public record ExampleResponse(
            String name, List<String> files, int lines, String riskClass, int tier, List<String> approvals) {

        static ExampleResponse of(PolicyExample example) {
            return new ExampleResponse(
                    example.name(),
                    example.files(),
                    example.lines(),
                    example.riskClass(),
                    example.tier().level(),
                    example.approvals().stream().sorted().toList());
        }
    }

    /**
     * The numbers say how many examples and work items were compared, and the lists hold only those that differ. Both
     * sides follow from the rules alone: {@code raisedByAgents} is the number of compared work items whose tier an
     * agent had raised, which is left out. {@code differingWorkItems} counts the work items that differ, which
     * {@code workItems} names only to those who may see all of them.
     */
    public record ComparisonResponse(
            String active,
            String version,
            int comparedExamples,
            int comparedWorkItems,
            int raisedByAgents,
            List<ExampleDifference> examples,
            int differingWorkItems,
            List<WorkItemDifference> workItems) {

        static ComparisonResponse of(PolicyComparison comparison) {
            return new ComparisonResponse(
                    comparison.active().toString(),
                    comparison.compared().toString(),
                    comparison.examples(),
                    comparison.workItems(),
                    comparison.raisedByAgents(),
                    comparison.exampleDifferences().stream()
                            .map(ExampleDifference::of)
                            .toList(),
                    comparison.differingWorkItems(),
                    comparison.workItemDifferences().stream()
                            .map(WorkItemDifference::of)
                            .toList());
        }
    }

    /** {@code policy} is the version that holds the example; {@code weaker} says that it would get less scrutiny. */
    public record ExampleDifference(
            String policy, String name, boolean weaker, ResultResponse active, ResultResponse compared) {

        static ExampleDifference of(PolicyComparison.ExampleDifference example) {
            return new ExampleDifference(
                    example.of().toString(),
                    example.name(),
                    example.difference().weaker(),
                    ResultResponse.of(example.difference().active()),
                    ResultResponse.of(example.difference().compared()));
        }
    }

    public record WorkItemDifference(
            String workItemId,
            boolean weaker,
            boolean raisedByAgent,
            ResultResponse active,
            ResultResponse compared) {

        static WorkItemDifference of(PolicyComparison.WorkItemDifference workItem) {
            return new WorkItemDifference(
                    workItem.workItemId().toString(),
                    workItem.difference().weaker(),
                    workItem.raisedByAgent(),
                    ResultResponse.of(workItem.difference().active()),
                    ResultResponse.of(workItem.difference().compared()));
        }
    }

    public record ResultResponse(int tier, List<String> requiredRoles) {

        static ResultResponse of(PolicyComparison.Result result) {
            return new ResultResponse(result.tier().level(), result.requiredRoles());
        }
    }
}
