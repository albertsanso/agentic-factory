package dev.asf.controlplane;

import dev.asf.agentexecution.api.AgentReleases;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.execution.api.SandboxApi;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.quality.adapter.api.EvaluationAdapter;
import dev.asf.quality.api.AgentEvaluations;
import dev.asf.quality.core.EvaluationReports;
import dev.asf.quality.core.SandboxCleanup;
import dev.asf.quality.core.SuiteCatalogue;
import dev.asf.quality.core.TrialGrader;
import dev.asf.quality.core.domain.port.TrialStages;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Stream;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/**
 * The suites of the files and what evaluations of agent versions need. With a wrong suite the process does not start;
 * {@code WorkflowConfiguration} publishes the suites.
 */
@Configuration
class EvaluationConfiguration {

    /** The directory is taken as text: see {@code WorkflowConfiguration}. */
    @Bean
    SuiteCatalogue suiteCatalogue(@Value("${asf.suites-dir}") String suitesDir, AgentCatalogue agents)
            throws IOException {
        return new SuiteCatalogue(
                SuiteFiles.read(Path.of(suitesDir)), agents.roles(), agents.rolesThatKeepChanges());
    }

    /** The stage of the role in the workflows that new work follows, those of projects last, and {@code implement} if it has none. */
    @Bean
    TrialStages trialStages(@Lazy Workflows workflows, ProjectRepository projects) {
        return role -> Stream.concat(
                        Arrays.stream(WorkKind.values()).flatMap(kind -> workflows.current(kind).stream()),
                        ProjectConfiguration.versionsInUse(projects, workflows))
                .flatMap(workflow -> workflow.stages().stream())
                .filter(stage -> stage.agentRole().equals(role))
                .map(CompiledWorkflow.Stage::id)
                .findFirst()
                .orElse("implement");
    }

    @Bean
    TrialGrader trialGrader(SandboxApi sandboxes, SandboxCleanup cleanup) {
        return new TrialGrader(sandboxes, cleanup);
    }

    @Bean
    EvaluationReports evaluationReports(@Lazy AgentReleases releases, @Lazy RunCosts costs) {
        return new EvaluationReports(releases, costs);
    }

    @Bean
    AgentEvaluations agentEvaluations(QueryBus queries) {
        return new EvaluationAdapter(queries);
    }
}
