package dev.asf.agentexecution.core.application.publishagentversions;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.agentexecution.core.InvalidAgentException;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.knowledge.api.ArtifactTypes;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Publishes the new versions of the folders, and releases the highest one of each role that has no released version.
 * A new version must agree with the released one of its role on whether changes are collected.
 */
public class PublishAgentVersionsCommandHandler extends DomainCommandHandler<PublishAgentVersionsCommand> {

    private final AgentVersionRepository repository;

    private final ReleasedVersions releases;
    private final Set<String> pricedModels;
    private final ArtifactTypes artifactTypes;
    private final Clock clock;

    public PublishAgentVersionsCommandHandler(
            AgentVersionRepository repository,
            ReleasedVersions releases,
            Set<String> pricedModels,
            ArtifactTypes artifactTypes,
            Clock clock) {
        this.releases = releases;
        this.clock = clock;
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
                var disagreement = disagreement(version);
                if (disagreement != null) {
                    return DomainCommandResponse.failResponse(disagreement);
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

    /** Which roles keep their changes is a property of the role, whatever version is released. */
    private String disagreement(AgentVersion version) {
        var released = releases.latest(version.role())
                .flatMap(release -> repository.find(version.role(), release.version()));
        if (released.isEmpty() || released.get().changes() == version.changes()) {
            return null;
        }
        return "%s: changes is %s, but %s in the released version %s of the role %s"
                .formatted(
                        version,
                        setting(version.changes()),
                        setting(released.get().changes()),
                        released.get().number(),
                        version.role());
    }

    private static String setting(ChangePolicy changes) {
        return changes.name().toLowerCase(Locale.ROOT);
    }
}
