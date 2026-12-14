package dev.asf.controlplane;

import dev.asf.projectworkflow.core.WorkflowCatalogue;
import dev.asf.projectworkflow.core.application.publishworkflows.PublishWorkflowsCommand;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.albertsanso.commons.command.CommandBus;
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
