package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.changedelivery.rest.DiagnosisController;
import dev.asf.agentexecution.rest.ReportController.ReportResponse;
import dev.asf.agentexecution.rest.UsageController.UsageResponse;
import dev.asf.changedelivery.rest.PullRequestController.PullRequestResponse;
import dev.asf.changedelivery.rest.ReviewController.ReviewResponse;
import dev.asf.governance.rest.BudgetController.BudgetResponse;
import dev.asf.governance.rest.GateController.GateResponse;
import dev.asf.governance.rest.GateController.OpenGate;
import dev.asf.governance.rest.RiskController.RiskResponse;
import dev.asf.governance.rest.SpecificationController.SpecificationResponse;
import dev.asf.platform.portal.SessionController.SessionResponse;
import dev.asf.quality.rest.VerificationController.VerificationResponse;
import dev.asf.projectworkflow.rest.ProjectController.ChecksResponse;
import dev.asf.projectworkflow.rest.ProjectController.PersonResponse;
import dev.asf.projectworkflow.rest.ProjectController.ProjectResponse;
import dev.asf.projectworkflow.rest.ProjectController.ProjectsResponse;
import dev.asf.projectworkflow.rest.ProjectDraftController.DraftResponse;
import dev.asf.projectworkflow.rest.WorkflowTemplateController.TemplatesResponse;
import dev.asf.workmanagement.rest.WorkItemController.WorkItemResponse;
import dev.asf.workmanagement.rest.WorkItemListController.PageResponse;
import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The portal has the types of the API written by hand, and tests them with example answers. Each example must have
 * exactly the fields of its Java record, so that a renamed, added or removed one fails here and not in the browser.
 */
class PortalExamplesTest {

    private static final Path EXAMPLES = Path.of("../portal/src/api/examples");

    /** By what the name of the file has before its first dot. */
    private static final Map<String, Class<?>> ANSWERS = Map.ofEntries(
            Map.entry("session", SessionResponse.class),
            Map.entry("work-items", PageResponse.class),
            Map.entry("work-item", WorkItemResponse.class),
            Map.entry("similar-work", dev.asf.workmanagement.rest.WorkItemController.SimilarWorkResponse.class),
            Map.entry("campaigns", dev.asf.workmanagement.rest.CampaignController.SummaryResponse.class),
            Map.entry("campaign", dev.asf.workmanagement.rest.CampaignController.CampaignResponse.class),
            Map.entry("overview", dev.asf.workmanagement.rest.OverviewController.OverviewResponse.class),
            Map.entry("delivery-figures", dev.asf.workmanagement.rest.DeliveryFiguresController.FiguresResponse.class),
            Map.entry("figure-work", dev.asf.workmanagement.rest.DeliveryFiguresController.FigureWorkResponse.class),
            Map.entry("gates", OpenGate.class),
            Map.entry("gate", GateResponse.class),
            Map.entry("specifications", SpecificationResponse.class),
            Map.entry("usage", UsageResponse.class),
            Map.entry("tasks", dev.asf.workmanagement.rest.TaskController.TaskResponse.class),
            Map.entry("budget", BudgetResponse.class),
            Map.entry("risk", RiskResponse.class),
            Map.entry("reports", ReportResponse.class),
            Map.entry("verifications", VerificationResponse.class),
            Map.entry("pull-request", PullRequestResponse.class),
            Map.entry("incidents", dev.asf.operations.rest.IncidentController.IncidentsResponse.class),
            Map.entry("incident", dev.asf.operations.core.IncidentDetails.class),
            Map.entry("merge-sample", dev.asf.governance.rest.AutomaticMergingController.SampleResponse.class),
            Map.entry("merge-samples", dev.asf.governance.rest.AutomaticMergingController.SampleResponse.class),
            Map.entry("automatic-merging", dev.asf.governance.rest.AutomaticMergingController.SwitchResponse.class),
            Map.entry("preview", dev.asf.preview.rest.PreviewController.PreviewResponse.class),
            Map.entry("preview-visit", dev.asf.preview.rest.PreviewController.VisitResponse.class),
            Map.entry("review", ReviewResponse.class),
            Map.entry("diagnosis", DiagnosisController.DiagnosisResponse.class),
            Map.entry("projects", ProjectsResponse.class),
            Map.entry("project", ProjectResponse.class),
            Map.entry("requirements", dev.asf.workmanagement.rest.RequirementController.BacklogResponse.class),
            Map.entry("requirement", dev.asf.workmanagement.rest.RequirementController.RequirementResponse.class),
            Map.entry("iterations", dev.asf.workmanagement.rest.IterationController.IterationsResponse.class),
            Map.entry("iteration", dev.asf.workmanagement.rest.IterationController.IterationResponse.class),
            Map.entry("impact", dev.asf.workmanagement.rest.IterationController.ImpactResponse.class),
            Map.entry("scope-approvals", dev.asf.workmanagement.rest.IterationController.ScopeApprovalResponse.class),
            Map.entry("releases", dev.asf.changedelivery.rest.ReleaseController.ReleasesResponse.class),
            Map.entry("release", dev.asf.changedelivery.rest.ReleaseController.ReleaseResponse.class),
            Map.entry("release-approvals", dev.asf.changedelivery.rest.ReleaseController.ReleaseApprovalsResponse.class),
            Map.entry("work-item-release", dev.asf.changedelivery.rest.ReleaseController.WorkItemReleaseResponse.class),
            Map.entry("project-checks", ChecksResponse.class),
            Map.entry("project-draft", DraftResponse.class),
            Map.entry("people", PersonResponse.class),
            Map.entry("agent-versions", dev.asf.agentexecution.core.VersionInUse.class),
            Map.entry("agent-role", dev.asf.agentexecution.core.RoleDetails.class),
            Map.entry("agent-version", dev.asf.agentexecution.core.VersionDetails.class),
            Map.entry("agent-version-check", dev.asf.agentexecution.core.VersionPreview.class),
            Map.entry("agent-releases", dev.asf.agentexecution.core.ReleaseRecord.class),
            Map.entry("agent-canaries", dev.asf.agentexecution.core.CanaryRecord.class),
            Map.entry("canary-comparison", dev.asf.agentexecution.core.CanaryComparison.class),
            Map.entry("agent-decisions", dev.asf.agentexecution.core.AgentDecision.class),
            Map.entry("evaluations", dev.asf.quality.core.EvaluationReport.class),
            Map.entry("runs", dev.asf.agentexecution.core.RunPage.class),
            Map.entry("run-trace", dev.asf.agentexecution.core.RunTrace.class),
            Map.entry("run-step", dev.asf.agentexecution.core.StepContent.class),
            Map.entry("run-budget", dev.asf.governance.core.RunBudgetView.class),
            Map.entry("workflow-templates", TemplatesResponse.class),
            Map.entry("workflow-versions", dev.asf.projectworkflow.rest.WorkflowVersionController.VersionsResponse.class),
            Map.entry("workflow-version", dev.asf.projectworkflow.rest.WorkflowVersionController.VersionResponse.class),
            Map.entry("workflow-published", dev.asf.projectworkflow.rest.WorkflowVersionController.PublishedResponse.class),
            Map.entry("workflow-drafts", dev.asf.projectworkflow.rest.WorkflowDraftController.DraftsResponse.class),
            Map.entry("workflow-draft", dev.asf.projectworkflow.rest.WorkflowDraftController.DraftResponse.class),
            Map.entry("workflow-check", dev.asf.projectworkflow.rest.WorkflowDraftController.CheckResponse.class));

    private final JsonMapper json = new JsonMapper();

    @Test
    void theExamplesOfThePortalHaveTheFieldsOfTheAnswers() throws IOException {
        var seen = new TreeSet<String>();
        /* What at least one example shows, so that no field is without an example of its content. */
        var filled = new TreeSet<String>();
        var problems = new ArrayList<String>();
        try (var files = Files.list(EXAMPLES)) {
            for (var file : files.sorted().toList()) {
                var name = file.getFileName().toString();
                var answer = name.substring(0, name.indexOf('.'));
                assertThat(ANSWERS).as(name).containsKey(answer);
                seen.add(answer);
                compare(name, answer, ANSWERS.get(answer), json.readTree(Files.readString(file)), problems, filled);
            }
        }

        assertThat(problems).isEmpty();
        assertThat(seen).isEqualTo(new TreeSet<>(ANSWERS.keySet()));
        var fields = new TreeSet<String>();
        ANSWERS.forEach((answer, type) -> fields(answer, type, fields));
        assertThat(filled).as("fields that some example fills").isEqualTo(fields);
    }

    record Sample(String name, List<Part> parts) {}

    record Part(int size) {}

    @Test
    void namesEveryFieldThatDiffers() {
        assertThat(differences("{\"name\":\"a\",\"parts\":[{\"size\":1}]}")).isEmpty();
        assertThat(differences("{\"title\":\"a\",\"parts\":[]}"))
                .containsExactly("sample: [parts, title] instead of [name, parts]");
        assertThat(differences("{\"name\":\"a\",\"parts\":[],\"more\":1}")).hasSize(1);
        assertThat(differences("{\"parts\":[]}")).hasSize(1);
        assertThat(differences("{\"name\":\"a\",\"parts\":[{\"size\":1},{\"length\":1}]}"))
                .containsExactly("sample.parts: [length] instead of [size]");
    }

    private List<String> differences(String example) {
        var problems = new ArrayList<String>();
        compare("sample", "sample", Sample.class, json.readTree(example), problems, new TreeSet<>());
        return problems;
    }

    /** Compares the names of the fields of an answer, and of those within it, with the components of its record. */
    private static void compare(
            String where, String field, Type type, JsonNode node, List<String> problems, TreeSet<String> filled) {
        if (node.isNull()) {
            return;
        }
        if (node.isArray()) {
            var element = type instanceof ParameterizedType list ? list.getActualTypeArguments()[0] : type;
            node.forEach(item -> compare(where, field, element, item, problems, filled));
            return;
        }
        if (!(type instanceof Class<?> answer) || !answer.isRecord()) {
            return;
        }
        var components = new TreeMap<String, Type>();
        for (var component : answer.getRecordComponents()) {
            components.put(component.getName(), component.getGenericType());
        }
        var names = new TreeSet<>(node.propertyNames());
        if (!names.equals(components.keySet())) {
            problems.add("%s: %s instead of %s".formatted(where, names, components.keySet()));
            return;
        }
        components.forEach((name, component) -> {
            var value = node.get(name);
            if (!value.isNull() && !(value.isArray() && value.isEmpty())) {
                filled.add(field + "." + name);
            }
            compare(where + "." + name, field + "." + name, component, value, problems, filled);
        });
    }

    private static void fields(String where, Type type, TreeSet<String> found) {
        var element = type instanceof ParameterizedType list ? list.getActualTypeArguments()[0] : type;
        if (element instanceof Class<?> answer && answer.isRecord()) {
            for (var component : answer.getRecordComponents()) {
                found.add(where + "." + component.getName());
                fields(where + "." + component.getName(), component.getGenericType(), found);
            }
        }
    }
}
