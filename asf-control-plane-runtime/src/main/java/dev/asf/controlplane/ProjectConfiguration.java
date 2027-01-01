package dev.asf.controlplane;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.execution.api.SandboxApi;
import dev.asf.governance.api.ActivePolicy;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.projectworkflow.core.ProjectChecks;
import dev.asf.projectworkflow.core.ProjectReader;
import dev.asf.platform.messaging.Subscription;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.WorkflowVersionReader;
import dev.asf.projectworkflow.core.application.settleworkflow.SettleWorkflowCommand;
import dev.asf.projectworkflow.core.domain.port.WorkflowText;
import dev.asf.workmanagement.api.IterationClosed;
import org.albertsanso.commons.command.CommandBus;
import dev.asf.projectworkflow.core.AgentRoles;
import dev.asf.projectworkflow.core.DraftChecks;
import dev.asf.projectworkflow.core.RecentSample;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.governance.api.RecordedRisks;
import dev.asf.governance.api.WorkHistory;
import dev.asf.workmanagement.api.RecentWork;
import java.time.Clock;
import dev.asf.projectworkflow.core.WorkflowDefinitionCheck;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublicationRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowWalks;
import dev.asf.workmanagement.api.IterationApi;
import dev.asf.projectworkflow.core.TemplateReader;
import dev.asf.projectworkflow.core.ChoosableVersions;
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
            ChoosableVersions versions,
            WorkflowDefinitionRepository definitions,
            People people,
            @Lazy ActivePolicy policy,
            SandboxApi sandboxes,
            @Lazy CoverageSupport coverage,
            @Lazy EndToEndSupport endToEnd,
            @Lazy ChangeDeliveryApi delivery,
            AgentRoles roles) {
        return new ProjectChecks(
                projects, versions, definitions, people, policy, sandboxes, coverage, endToEnd, delivery, roles);
    }

    @Bean
    DraftChecks draftChecks(
            WorkflowDefinitionRepository definitions,
            WorkflowPublicationRepository publications,
            WorkflowDefinitionCheck check,
            AgentRoles roles,
            WorkflowWalks walks,
            @Lazy ActivePolicy policy,
            ProjectRepository projects,
            ProjectChecks checks,
            @Lazy IterationApi iterations,
            @Lazy RecentWork work,
            @Lazy WorkHistory history,
            @Lazy RecordedRisks risks,
            @Lazy RunCosts costs,
            Clock clock) {
        return new DraftChecks(
                definitions, publications, check, roles, walks, policy, projects, checks, iterations,
                new RecentSample(work, history, risks, costs, clock));
    }

    @Bean
    WorkflowVersionReader workflowVersionReader(
            WorkflowCatalogue catalogue,
            WorkflowDefinitionRepository definitions,
            WorkflowPublicationRepository publications,
            ChoosableVersions versions,
            ProjectRepository projects,
            WorkflowText text) {
        return new WorkflowVersionReader(catalogue, definitions, publications, versions, projects, text);
    }

    /** A version that was published during the iteration applies from here on. */
    @Bean
    Subscription<IterationClosed> settleWorkflowOfAClosedIteration(CommandBus commands) {
        return new Subscription<>(IterationClosed.class, (_, event) -> {
            var response = commands.push(new SettleWorkflowCommand(event.project()));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    @Bean
    ProjectReader projectReader(
            ProjectChecks checks,
            ChoosableVersions versions,
            WorkflowDefinitionRepository definitions,
            @Lazy ActivePolicy policy) {
        return new ProjectReader(checks, versions, definitions, policy);
    }

    @Bean
    TemplateReader templateReader(ChoosableVersions versions, @Lazy ActivePolicy policy) {
        return new TemplateReader(versions, policy);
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
