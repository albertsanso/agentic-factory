package dev.asf.knowledge.core.application.storeartifact;

import dev.asf.knowledge.core.ArtifactDetails;
import dev.asf.knowledge.core.ArtifactSchemas;
import dev.asf.knowledge.core.InvalidArtifactException;
import dev.asf.knowledge.core.Sha256;
import dev.asf.knowledge.core.domain.model.Artifact;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import dev.asf.knowledge.core.domain.port.ArtifactTypeRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Always validates: whoever produced the content may be wrong or out of date. Throws
 * {@link InvalidArtifactException}, and stores nothing, if the type is not published or the artifact breaks its
 * schema: the content, or for a type whose content is not JSON ({@link ArtifactSchemas#describesAttributes}) the
 * attributes, while the content is stored as it is. The response is the {@link ArtifactDetails} of the stored
 * artifact.
 */
public class StoreArtifactCommandHandler extends DomainCommandHandler<StoreArtifactCommand> {

    /** Writers of one work item, stage and type race for a version; the loser takes the next one. */
    private static final int ATTEMPTS = 5;

    private final ArtifactRepository artifacts;
    private final ArtifactTypeRepository types;

    public StoreArtifactCommandHandler(ArtifactRepository artifacts, ArtifactTypeRepository types) {
        this.artifacts = artifacts;
        this.types = types;
    }

    @Override
    public DomainCommandResponse handle(StoreArtifactCommand command) {
        var existing = artifacts.find(command.artifactId());
        if (existing.isPresent()) {
            return DomainCommandResponse.successResponse(ArtifactDetails.of(existing.get()));
        }
        var type = types.find(command.type(), command.schemaVersion())
                .orElseThrow(() -> new InvalidArtifactException("There is no published version %s of the artifact type '%s'"
                        .formatted(command.schemaVersion(), command.type())));
        var errors = ArtifactSchemas.describesAttributes(type.schema())
                ? ArtifactSchemas.attributeErrors(type.schema(), command.attributes())
                : ArtifactSchemas.errors(type.schema(), command.content());
        if (!errors.isEmpty()) {
            throw new InvalidArtifactException("The artifact of type %s@%s breaks its schema: %s"
                    .formatted(command.type(), command.schemaVersion(), String.join("; ", errors)));
        }
        var sha256 = Sha256.of(command.content());
        for (var attempt = 0; attempt < ATTEMPTS; attempt++) {
            var version = artifacts.latestVersion(command.workItemId(), command.stage(), command.type()) + 1;
            var artifact = Artifact.store(
                    command.artifactId(),
                    command.workItemId(),
                    command.stage(),
                    command.type(),
                    version,
                    command.runId(),
                    command.attempt(),
                    command.schemaVersion(),
                    sha256,
                    command.content().length,
                    command.attributes());
            if (artifacts.add(artifact, command.content())) {
                return DomainCommandResponse.successResponse(
                        ArtifactDetails.of(artifacts.find(artifact.id()).orElse(artifact)));
            }
            // The id is taken: another caller stored the same artifact meanwhile.
            var stored = artifacts.find(command.artifactId());
            if (stored.isPresent()) {
                return DomainCommandResponse.successResponse(ArtifactDetails.of(stored.get()));
            }
        }
        throw new IllegalStateException("No free version of %s of work item %s after %d tries"
                .formatted(command.type(), command.workItemId().value(), ATTEMPTS));
    }
}
