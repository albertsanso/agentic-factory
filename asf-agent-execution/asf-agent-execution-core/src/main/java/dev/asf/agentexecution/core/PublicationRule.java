package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.knowledge.api.ArtifactTypes;
import java.util.Locale;
import java.util.Optional;

/** What a valid definition must agree with before it is published: the artifact types, and the released version. */
public class PublicationRule {

    private final AgentVersionRepository versions;
    private final ReleasedVersions releases;
    private final ArtifactTypes artifactTypes;

    public PublicationRule(AgentVersionRepository versions, ReleasedVersions releases, ArtifactTypes artifactTypes) {
        this.versions = versions;
        this.releases = releases;
        this.artifactTypes = artifactTypes;
    }

    /** Why its reports would have no schema, or empty. */
    public Optional<String> unknownType(AgentVersion version) {
        var produces = version.produces();
        return artifactTypes.find(produces.type(), produces.version()).isPresent()
                ? Optional.empty()
                : Optional.of("%s produces %s, which is not a published artifact type".formatted(version, produces));
    }

    /**
     * Why a new version does not fit its role, or empty. Which roles keep their changes is a property of the role,
     * whatever version is released.
     */
    public Optional<String> disagreement(AgentVersion version) {
        return releases.latest(version.role())
                .flatMap(release -> versions.find(version.role(), release.version()))
                .filter(released -> released.changes() != version.changes())
                .map(released -> "%s: changes is %s, but %s in the released version %s of the role %s"
                        .formatted(
                                version,
                                setting(version.changes()),
                                setting(released.changes()),
                                released.number(),
                                version.role()));
    }

    private static String setting(ChangePolicy changes) {
        return changes.name().toLowerCase(Locale.ROOT);
    }
}
