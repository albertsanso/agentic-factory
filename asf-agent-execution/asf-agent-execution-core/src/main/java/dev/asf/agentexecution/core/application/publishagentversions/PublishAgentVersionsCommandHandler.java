package dev.asf.agentexecution.core.application.publishagentversions;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.agentexecution.core.InvalidAgentException;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.knowledge.api.ArtifactTypes;
import java.util.ArrayList;
import java.util.Set;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class PublishAgentVersionsCommandHandler extends DomainCommandHandler<PublishAgentVersionsCommand> {

    private final AgentVersionRepository repository;

    private final Set<String> pricedModels;
    private final ArtifactTypes artifactTypes;

    public PublishAgentVersionsCommandHandler(
            AgentVersionRepository repository, Set<String> pricedModels, ArtifactTypes artifactTypes) {
        this.pricedModels = Set.copyOf(pricedModels);
        this.repository = repository;
        this.artifactTypes = artifactTypes;
    }

    @Override
    public DomainCommandResponse handle(PublishAgentVersionsCommand command) {
        AgentCatalogue catalogue;
        try {
            catalogue = new AgentCatalogue(command.definitions(), pricedModels);
        } catch (InvalidAgentException e) {
            return DomainCommandResponse.failResponse(e.getMessage());
        }
        var unpublished = new ArrayList<AgentVersion>();
        for (var version : catalogue.versions()) {
            var produces = version.produces();
            if (artifactTypes.find(produces.type(), produces.version()).isEmpty()) {
                return DomainCommandResponse.failResponse("%s produces %s, which is not a published artifact type"
                        .formatted(version, produces));
            }
            var published = repository.find(version.role(), version.number());
            if (published.isEmpty()) {
                unpublished.add(version);
            } else if (!published.get().contentHash().equals(version.contentHash())) {
                return DomainCommandResponse.failResponse(
                        "%s is published with other content. A change needs a new version.".formatted(version));
            }
        }
        repository.add(unpublished);
        return DomainCommandResponse.successResponse(unpublished.size());
    }
}
