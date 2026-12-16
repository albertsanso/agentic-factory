package dev.asf.controlplane;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.agentexecution.core.DeclaredAgent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
    AgentCatalogue agentCatalogue(AgentDeclarations declarations, PricedModels priced) {
        return new AgentCatalogue(declarations.definitions(), priced.names());
    }
}
