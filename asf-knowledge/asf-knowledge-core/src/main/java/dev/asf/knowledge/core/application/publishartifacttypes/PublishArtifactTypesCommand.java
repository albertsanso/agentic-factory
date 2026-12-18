package dev.asf.knowledge.core.application.publishartifacttypes;

import dev.asf.knowledge.core.DeclaredArtifactType;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Publishes the declared versions that are not yet. Throws if one is not a JSON Schema, or if a published version is
 * declared with other content; then nothing is published.
 */
public class PublishArtifactTypesCommand extends DomainCommand {

    private final List<DeclaredArtifactType> declared;

    public PublishArtifactTypesCommand(List<DeclaredArtifactType> declared) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.declared = List.copyOf(declared);
    }

    public List<DeclaredArtifactType> declared() {
        return declared;
    }
}
