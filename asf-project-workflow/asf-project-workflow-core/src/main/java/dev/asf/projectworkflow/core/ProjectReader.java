package dev.asf.projectworkflow.core;

import dev.asf.governance.api.ActivePolicy;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import java.util.TreeMap;

/** Composes what people read of a project. */
public class ProjectReader {

    private final ProjectChecks checks;
    private final ChoosableVersions versions;
    private final WorkflowDefinitionRepository published;
    private final ActivePolicy policy;

    public ProjectReader(
            ProjectChecks checks,
            ChoosableVersions versions,
            WorkflowDefinitionRepository published,
            ActivePolicy policy) {
        this.checks = checks;
        this.versions = versions;
        this.published = published;
        this.policy = policy;
    }

    public ProjectDetails read(Project project) {
        var settings = project.settings();
        var demands = policy.demands();
        var riskClass = demands.riskClass(settings.riskClass()).orElse(null);
        var workflow = published.find(settings.workflow());
        var required = new TreeMap<String, RiskTier>(settings.approvals());
        ProjectFloor.lower(
                required,
                workflow.map(definition -> ProjectFloor.approvals(demands, riskClass, definition))
                        .orElseGet(() -> ProjectFloor.ofPolicy(demands, riskClass)));
        var findings = checks.lacks(project);
        return new ProjectDetails(
                project.key(),
                settings,
                project.revision(),
                required,
                workflow.flatMap(versions::newer).orElse(null),
                findings.problems(),
                findings.warnings(),
                project.next() == null ? null : waiting(project));
    }

    /** With what keeps the project from taking on the version that waits, apart from an iteration. */
    private ProjectDetails.Waiting waiting(Project project) {
        var next = project.next();
        var reasons = versions.find(next.ref())
                .map(definition -> checks.checkFollowing(project, definition).problems().stream()
                        .map(ProjectProblem::message)
                        .toList())
                .orElseGet(() -> versions.refusal(next.ref()).stream().toList());
        return new ProjectDetails.Waiting(next.ref(), next.by(), reasons);
    }
}
