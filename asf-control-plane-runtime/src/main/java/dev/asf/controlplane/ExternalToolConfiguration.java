package dev.asf.controlplane;

import dev.asf.agentexecution.core.ExternalToolOffers;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.agentexecution.core.domain.port.ToolApprovers;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.toolgateway.api.ToolServers;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.Environment;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** The external tool servers of {@code config/tool-servers.yaml}. With a mistake in it the process does not start. */
@Configuration
class ExternalToolConfiguration {

    /** The path is taken as text: see {@code WorkflowConfiguration}. Without the file there are no servers. */
    @Bean
    ToolServers toolServers(@Value("${asf.tool-servers-file}") String file, Environment environment) {
        return read(Path.of(file), DeliveryConfiguration.RepositoryFile.read(environment).keySet());
    }

    static ToolServers read(Path file, Set<String> repositories) {
        if (!Files.exists(file)) {
            return ToolServers.NONE;
        }
        ToolServers servers;
        try {
            servers = ToolServers.parse(
                    new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            throw new IllegalStateException(file + ": " + e.getMessage(), e);
        }
        for (var server : servers.byName().values()) {
            if (server.repositories() == null) {
                continue;
            }
            server.repositories().stream()
                    .filter(name -> !repositories.contains(name))
                    .findFirst()
                    .ifPresent(name -> {
                        throw new IllegalStateException("%s: Server '%s': there is no repository '%s'"
                                .formatted(file, server.name(), name));
                    });
        }
        return servers;
    }

    @Bean
    ExternalToolOffers externalToolOffers(ToolServers servers, @Lazy ExternalTools tools) {
        return new ExternalToolOffers(servers, tools);
    }

    @Bean
    ToolApprovers toolApprovers(@Lazy Approvers approvers) {
        return user -> approvers.rolesOf(user).contains(Approvers.SECURITY);
    }
}
