package dev.asf.knowledge.core.application.publishartifacttypes;

import dev.asf.knowledge.core.ArtifactSchemas;
import dev.asf.knowledge.core.InvalidArtifactTypeException;
import dev.asf.knowledge.core.Sha256;
import dev.asf.knowledge.core.domain.model.ArtifactType;
import dev.asf.knowledge.core.domain.port.ArtifactTypeRepository;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** A published version never changes: declaring it with other content is an error, not an update. */
public class PublishArtifactTypesCommandHandler extends DomainCommandHandler<PublishArtifactTypesCommand> {

    private final ArtifactTypeRepository types;

    public PublishArtifactTypesCommandHandler(ArtifactTypeRepository types) {
        this.types = types;
    }

    @Override
    public DomainCommandResponse handle(PublishArtifactTypesCommand command) {
        var toPublish = new ArrayList<ArtifactType>();
        for (var declared : command.declared()) {
            try {
                ArtifactSchemas.requireValid(declared.schema());
            } catch (InvalidArtifactTypeException e) {
                throw new InvalidArtifactTypeException(declared.source() + ": " + e.getMessage(), e);
            }
            var hash = Sha256.of(declared.schema().getBytes(StandardCharsets.UTF_8));
            var published = types.find(declared.type(), declared.version());
            if (published.isPresent()) {
                if (!published.get().contentHash().equals(hash)) {
                    throw new InvalidArtifactTypeException("%s: %s@%s is published with other content"
                            .formatted(declared.source(), declared.type(), declared.version()));
                }
                continue;
            }
            toPublish.add(new ArtifactType(declared.type(), declared.version(), declared.schema(), hash));
        }
        toPublish.forEach(types::insertIfAbsent);
        return DomainCommandResponse.successResponse(toPublish.size());
    }
}
