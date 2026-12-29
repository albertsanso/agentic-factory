package dev.asf.projectworkflow.rest;

import dev.asf.governance.api.PolicyDemands;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.core.WorkflowTemplates;
import dev.asf.projectworkflow.core.WorkflowTemplates.Template;
import dev.asf.projectworkflow.core.application.findworkflowtemplates.FindWorkflowTemplatesQuery;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Compares the workflow versions that a project can follow. */
@RestController
public class WorkflowTemplateController {

    private final QueryBus queries;

    public WorkflowTemplateController(QueryBus queries) {
        this.queries = queries;
    }

    /** With a class, also which versions its projects cannot choose. */
    @GetMapping("/workflow-templates")
    public TemplatesResponse all(@RequestParam(name = "class", required = false) String riskClass) {
        var asked = riskClass == null || riskClass.isBlank() ? null : riskClass;
        DomainQueryResponse<WorkflowTemplates> response = queries.push(new FindWorkflowTemplatesQuery(asked));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "The active policy does not define the risk class '%s'".formatted(asked));
        }
        return TemplatesResponse.of(response.getResponse());
    }

    /**
     * {@code riskClasses} are those of the active policy {@code policy}; if there are none, {@code policiesWithClasses}
     * are the published versions that define some, newest first.
     */
    public record TemplatesResponse(
            String policy,
            List<RiskClassResponse> riskClasses,
            List<String> policiesWithClasses,
            List<TemplateResponse> templates) {

        static TemplatesResponse of(WorkflowTemplates found) {
            return new TemplatesResponse(
                    found.policy().version(),
                    found.policy().classes().stream().map(RiskClassResponse::of).toList(),
                    found.policy().versionsWithClasses(),
                    found.templates().stream().map(TemplateResponse::of).toList());
        }
    }

    /** What the class asks for besides what every change needs. */
    public record RiskClassResponse(
            String name, Map<String, Integer> approvals, boolean specification, List<String> checks) {

        static RiskClassResponse of(PolicyDemands.RiskClass riskClass) {
            return new RiskClassResponse(
                    riskClass.name(),
                    ProjectController.levels(riskClass.approvals()),
                    riskClass.specification(),
                    riskClass.checks().stream().sorted().map(QualityCheck::label).toList());
        }
    }

    /**
     * {@code title} and {@code use} are null if the file says nothing. {@code approvals} are those of the version, the
     * policy and the class together, and {@code approvalFrom} is the lowest tier from which people approve a change, or
     * null if they never do. {@code reasons} say why a project of the class cannot choose the version; empty if it can.
     */
    public record TemplateResponse(
            String workflow,
            String title,
            String use,
            List<StageResponse> stages,
            List<String> checks,
            boolean specification,
            Map<String, Integer> approvals,
            Integer approvalFrom,
            boolean choosable,
            List<String> reasons,
            IterationsResponse iterations,
            WorkflowDraftController.ReleaseRequest release,
            String origin) {

        static TemplateResponse of(Template template) {
            var stages = template.definition().stages();
            var description = template.description();
            var first = stages.getFirst().gate();
            return new TemplateResponse(
                    template.definition().ref().toString(),
                    description == null ? null : description.title(),
                    description == null ? null : description.use(),
                    stages.stream().map(StageResponse::of).toList(),
                    stages.stream()
                            .filter(stage -> stage.exit() != null)
                            .map(stage -> stage.exit().checks())
                            .flatMap(Collection::stream)
                            .distinct()
                            .sorted()
                            .toList(),
                    first != null && first.asksRequester(),
                    ProjectController.levels(template.approvals()),
                    template.approvals().values().stream()
                            .min(RiskTier::compareTo)
                            .map(RiskTier::level)
                            .orElse(null),
                    template.unfit().isEmpty(),
                    template.unfit(),
                    IterationsResponse.of(template.definition()),
                    WorkflowDraftController.ReleaseRequest.of(template.definition().release()),
                    template.fromPortal() ? "portal" : "file");
        }
    }

    /**
     * {@code required} says that projects must work in iterations, and {@code possible} that they can: only a version
     * that writes specifications links requirements to tests. The approvers are roles, and empty if nobody is asked.
     */
    public record IterationsResponse(
            boolean possible, boolean required, List<String> scopeApprovers, List<String> changeApprovers) {

        static IterationsResponse of(WorkflowDefinition definition) {
            var rules = definition.iterations();
            return new IterationsResponse(
                    definition.specifies(),
                    rules != null && rules.required(),
                    rules == null ? List.of() : rules.scopeApprovers(),
                    rules == null ? List.of() : rules.changeApprovers());
        }
    }

    /** {@code gate} has the lowest tier of each approver role that decides after the stage, or is null. */
    public record StageResponse(
            String id, String agent, Map<String, Integer> gate, List<String> checks, Integer minCoverage) {

        static StageResponse of(Stage stage) {
            return new StageResponse(
                    stage.id(),
                    stage.agentRole(),
                    stage.gate() == null ? null : ProjectController.levels(stage.gate().approvers()),
                    stage.exit() == null ? List.of() : stage.exit().checks(),
                    stage.exit() == null ? null : stage.exit().minCoverage());
        }
    }
}
