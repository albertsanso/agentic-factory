package dev.asf.controlplane;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.agentexecution.core.application.publishagentversions.PublishAgentVersionsCommand;
import dev.asf.controlplane.AgentConfiguration.AgentDeclarations;
import dev.asf.controlplane.ArtifactTypeConfiguration.ArtifactTypeDeclarations;
import dev.asf.knowledge.core.application.publishartifacttypes.PublishArtifactTypesCommand;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.application.publishworkflows.PublishWorkflowsCommand;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The workflow definitions of the files, and the publication of those and of the agents. With a wrong one the
 * process does not start.
 */
@Configuration
class WorkflowConfiguration {

    /**
     * The directories are taken as text: Spring would resolve a relative {@code Path} against the web server's
     * files and not the working directory.
     */
    @Bean
    WorkflowCatalogue workflowCatalogue(
            @Value("${asf.workflows-dir}") String workflowsDir,
            @Value("${asf.workflow}") String workflow,
            @Value("${asf.review-workflow}") String reviewWorkflow,
            AgentCatalogue agents)
            throws IOException {
        var workflows = Path.of(workflowsDir);
        var catalogue = new WorkflowCatalogue(
                WorkflowFiles.read(workflows),
                agents.roles(),
                agents.rolesThatKeepChanges(),
                workflow,
                reviewWorkflow,
                workflows.toAbsolutePath().toString());
        if (catalogue.currentReview().isEmpty()) {
            LoggerFactory.getLogger(WorkflowConfiguration.class)
                    .info(
                            "Reviews of pull requests are not available: no file in {} defines the workflow '{}'",
                            workflows.toAbsolutePath(),
                            reviewWorkflow);
        }
        return catalogue;
    }

    /**
     * Publishes once all beans exist and before anything that starts with them: the web server, the outbox
     * relay and DBOS. So no work item and no run can name a version that is not stored. Artifact types go first, as agents
     * name them, and agents before workflows, as these name their roles.
     */
    @Bean
    SmartInitializingSingleton publishDefinitions(
            CommandBus commands,
            ArtifactTypeDeclarations types,
            AgentDeclarations agents,
            WorkflowCatalogue catalogue) {
        return () -> {
            publish(commands, new PublishArtifactTypesCommand(types.definitions()));
            publish(commands, new PublishAgentVersionsCommand(agents.definitions()));
            publish(commands, new PublishWorkflowsCommand(catalogue.definitions()));
        };
    }

    private static void publish(CommandBus commands, DomainCommand command) {
        var response = commands.push(command);
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    /** Nobody could decide such a gate. It is no reason not to start: work below its tier is not affected. */
    @Bean
    ApplicationRunner warnAboutRolesNobodyHas(Workflows workflows, ApiUsers users) {
        return _ -> rolesNobodyHas(workflows.current(), users.approverRoles())
                .forEach(LoggerFactory.getLogger(WorkflowConfiguration.class)::warn);
    }

    static List<String> rolesNobodyHas(CompiledWorkflow workflow, Set<String> held) {
        return workflow.stages().stream()
                .filter(stage -> stage.gate() != null)
                .flatMap(stage -> stage.gate().approvers().keySet().stream()
                        .sorted()
                        .filter(role -> !held.contains(role))
                        .map(role -> "No user has the approver role '%s' that the gate of stage '%s' of workflow %s "
                                        .formatted(role, stage.id(), workflow.ref())
                                + "needs; work that reaches it waits until one has"))
                .toList();
    }
}
