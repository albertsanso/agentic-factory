package dev.asf.knowledge.core.domain.port;

import dev.asf.knowledge.core.domain.model.ArtifactType;
import java.util.Optional;

public interface ArtifactTypeRepository {

    Optional<ArtifactType> find(String type, String version);

    /** Does nothing if the version is published. */
    void insertIfAbsent(ArtifactType type);
}
