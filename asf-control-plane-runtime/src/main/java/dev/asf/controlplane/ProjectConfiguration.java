package dev.asf.controlplane;

import dev.asf.execution.api.SandboxApi;
import dev.asf.governance.api.ActivePolicy;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.projectworkflow.core.ProjectChecks;
import dev.asf.projectworkflow.core.ProjectReader;
import dev.asf.projectworkflow.core.TemplateReader;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.quality.api.CoverageSupport;
import dev.asf.quality.api.EndToEndSupport;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/** What setting up projects needs, and what is checked at startup about those that exist. */
@Configuration
class ProjectConfiguration {

    @Bean
    ProjectChecks projectChecks(
            ProjectRepository projects,
            WorkflowCatalogue catalogue,
            WorkflowDefinitionRepository definitions,
            People people,
            @Lazy ActivePolicy policy,
            SandboxApi sandboxes,
            @Lazy CoverageSupport coverage,
            @Lazy EndToEndSupport endToEnd) {
        return new ProjectChecks(projects, catalogue, definitions, people, policy, sandboxes, coverage, endToEnd);
    }

    @Bean
    ProjectReader projectReader(
            ProjectChecks checks,
            WorkflowCatalogue catalogue,
            WorkflowDefinitionRepository definitions,
            @Lazy ActivePolicy policy) {
        return new ProjectReader(checks, catalogue, definitions, policy);
    }

    @Bean
    TemplateReader templateReader(WorkflowCatalogue catalogue, @Lazy ActivePolicy policy) {
        return new TemplateReader(catalogue, policy);
    }

    /** No reason not to start: work that needs what is missing waits, and the project shows it too. */
    @Bean
    ApplicationRunner warnAboutWhatProjectsLack(ProjectRepository projects, ProjectChecks checks) {
        return _ -> projects.all().forEach(project -> {
            var findings = checks.lacks(project);
            Stream.of(findings.problems(), findings.warnings())
                    .flatMap(List::stream)
                    .forEach(problem -> LoggerFactory.getLogger(ProjectConfiguration.class)
                            .warn("Project '{}': {}", project.key(), problem.message()));
        });
    }

    /** The versions that projects follow, also those whose files are gone. */
    static Stream<CompiledWorkflow> versionsInUse(ProjectRepository projects, Workflows workflows) {
        return projects.all().stream()
                .map(project -> project.settings().workflow())
                .distinct()
                .flatMap(ref -> workflows.find(ref).stream());
    }

    /**
     * Work that starts now could never meet what its workflow asks about coverage in a repository that cannot be
     * measured, so the process does not start: each version is held against the repositories whose work follows it.
     */
    static void requireMeasurable(
            ProjectRepository projects, Workflows workflows, CoverageSettings coverage, PreviewSettings preview) {
        var all = projects.all();
        for (var project : all) {
            workflows.find(project.settings().workflow())
                    .ifPresent(workflow -> {
                        coverage.requireMeasurable(workflow, project.settings().repositories());
                        preview.requireTested(workflow, project.settings().repositories());
                    });
        }
        var taken = all.stream()
                .map(Project::settings)
                .flatMap(settings -> settings.repositories().stream())
                .toList();
        coverage.requireMeasurable(
                workflows.current(),
                coverage.repositories().stream()
                        .filter(repository -> !taken.contains(repository))
                        .toList());
        preview.requireTested(
                workflows.current(),
                preview.repositories().stream()
                        .filter(repository -> !taken.contains(repository))
                        .toList());
    }
}
