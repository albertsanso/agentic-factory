package dev.asf.controlplane;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.agentexecution.core.AgentDefinitionCheck;
import dev.asf.agentexecution.core.DeclaredAgent;
import dev.asf.agentexecution.core.PublicationRule;
import dev.asf.agentexecution.core.VersionDrafts;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.Operators;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.knowledge.api.ArtifactTypes;
import dev.asf.projectworkflow.core.domain.model.Person;
import dev.asf.toolgateway.api.ToolServers;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/**
 * The agent definitions of the files. With a wrong one the process does not start.
 * {@code WorkflowConfiguration} publishes them.
 */
@Configuration
class AgentConfiguration {

    record AgentDeclarations(List<DeclaredAgent> definitions) {}

    /** The models that have a price; an agent version may name no other. */
    record PricedModels(Set<String> names) {}

    @Bean
    PricedModels pricedModels(@Value("${asf.model-prices-file}") String pricesFile) throws IOException {
        return new PricedModels(PricedModelsFile.read(Path.of(pricesFile)));
    }

    /** The directory is taken as text: see {@code WorkflowConfiguration}. */
    @Bean
    AgentDeclarations agentDeclarations(@Value("${asf.agents-dir}") String agentsDir) throws IOException {
        return new AgentDeclarations(AgentFiles.read(Path.of(agentsDir)));
    }

    @Bean
    AgentCatalogue agentCatalogue(AgentDeclarations declarations, PricedModels priced, ToolServers toolServers) {
        return new AgentCatalogue(declarations.definitions(), priced.names(), toolServers.toolNames());
    }

    /** The users file says who is one. */
    @Bean
    Operators operators(ApiUsers users) {
        return user -> users.find(user).filter(Person::operator).isPresent();
    }

    /** For the versions that people publish without a folder: the same rules. */
    @Bean
    VersionDrafts versionDrafts(
            PublishedVersions published,
            AgentVersionRepository versions,
            ReleasedVersions releases,
            @Lazy ArtifactTypes artifactTypes,
            PricedModels priced,
            ToolServers toolServers) {
        return new VersionDrafts(
                published,
                new AgentDefinitionCheck(priced.names(), toolServers.toolNames()),
                new PublicationRule(versions, releases, artifactTypes));
    }
}
