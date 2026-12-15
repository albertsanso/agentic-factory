package dev.asf.controlplane;

import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.application.publishworkflows.PublishWorkflowsCommand;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The workflow definitions of the files. With a wrong one the process does not start. */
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
            @Value("${asf.agents-dir}") String agentsDir)
            throws IOException {
        var workflows = Path.of(workflowsDir);
        return new WorkflowCatalogue(
                WorkflowFiles.read(workflows),
                roles(Path.of(agentsDir)),
                workflow,
                workflows.toAbsolutePath().toString());
    }

    /**
     * Publishes once all beans exist and before anything that starts with them: the web server, the outbox
     * relay and DBOS. So no work item can name a version that is not stored.
     */
    @Bean
    SmartInitializingSingleton publishWorkflows(CommandBus commands, WorkflowCatalogue catalogue) {
        return () -> {
            var response = commands.push(new PublishWorkflowsCommand(catalogue.definitions()));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        };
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

    /** The directories that have a prompt, as the agent worker requires it. */
    private static Set<String> roles(Path agents) throws IOException {
        var roles = new HashSet<String>();
        try (var directories = Files.newDirectoryStream(agents, Files::isDirectory)) {
            for (var role : directories) {
                if (Files.exists(role.resolve("prompt.md"))) {
                    roles.add(role.getFileName().toString());
                }
            }
        }
        return roles;
    }
}
