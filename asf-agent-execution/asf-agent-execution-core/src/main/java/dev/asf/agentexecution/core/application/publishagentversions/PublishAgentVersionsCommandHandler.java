package dev.asf.agentexecution.core.application.publishagentversions;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.agentexecution.core.DeclaredAgent;
import dev.asf.agentexecution.core.InvalidAgentException;
import dev.asf.agentexecution.core.PublicationRule;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.knowledge.api.ArtifactTypes;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Set;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Publishes the new versions of the folders, and releases the highest one of each role that has no released version.
 * A new version must agree with the released one of its role on whether changes are collected, and
 * must not have a number of those that people publish without a folder.
 */
public class PublishAgentVersionsCommandHandler extends DomainCommandHandler<PublishAgentVersionsCommand> {

    private final AgentVersionRepository repository;

    private final ReleasedVersions releases;
    private final Set<String> pricedModels;
    private final Set<String> externalTools;
    private final PublicationRule rule;
    private final Clock clock;

    public PublishAgentVersionsCommandHandler(
            AgentVersionRepository repository,
            ReleasedVersions releases,
            Set<String> pricedModels,
            ArtifactTypes artifactTypes,
            Clock clock) {
        this(repository, releases, pricedModels, Set.of(), artifactTypes, clock);
    }

    public PublishAgentVersionsCommandHandler(
            AgentVersionRepository repository,
            ReleasedVersions releases,
            Set<String> pricedModels,
            Set<String> externalTools,
            ArtifactTypes artifactTypes,
            Clock clock) {
        this.externalTools = Set.copyOf(externalTools);
        this.releases = releases;
        this.clock = clock;
        this.pricedModels = Set.copyOf(pricedModels);
        this.repository = repository;
        this.rule = new PublicationRule(repository, releases, artifactTypes);
    }

    @Override
    public DomainCommandResponse handle(PublishAgentVersionsCommand command) {
        AgentCatalogue catalogue;
        try {
            catalogue = new AgentCatalogue(command.definitions(), pricedModels, externalTools);
        } catch (InvalidAgentException e) {
            return DomainCommandResponse.failResponse(e.getMessage());
        }
        var folders = command.definitions().stream()
                .collect(Collectors.toMap(
                        agent -> agent.role() + "@" + agent.version(), DeclaredAgent::folder, (first, _) -> first));
        var unpublished = new ArrayList<AgentVersion>();
        for (var version : catalogue.versions()) {
            var unknownType = rule.unknownType(version);
            if (unknownType.isPresent()) {
                return DomainCommandResponse.failResponse(unknownType.get());
            }
            var published = repository.find(version.role(), version.number());
            if (published.isEmpty()) {
                if (version.number().ofPortal()) {
                    return DomainCommandResponse.failResponse(
                            "%s: the last number is %d or more, which is for versions that people publish without a folder"
                                    .formatted(folders.get(version.toString()), AgentVersionNumber.FIRST_OF_PORTAL));
                }
                var disagreement = rule.disagreement(version);
                if (disagreement.isPresent()) {
                    return DomainCommandResponse.failResponse(disagreement.get());
                }
                unpublished.add(version);
            } else if (!published.get().contentHash().equals(version.contentHash())) {
                return DomainCommandResponse.failResponse(
                        "%s is published with other content. A change needs a new version.".formatted(version));
            }
        }
        repository.add(unpublished);
        for (var role : catalogue.roles()) {
            if (releases.latest(role).isEmpty()) {
                // Another process that started at the same time may have been first: its release holds.
                releases.add(AgentRelease.initial(role, catalogue.highest(role).orElseThrow(), clock.instant()));
            }
        }
        return DomainCommandResponse.successResponse(unpublished.size());
    }
}
