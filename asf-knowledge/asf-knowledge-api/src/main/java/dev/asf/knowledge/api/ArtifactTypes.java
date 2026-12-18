package dev.asf.knowledge.api;

import java.util.Optional;

/** The published types of artifacts. */
public interface ArtifactTypes {

    Optional<ArtifactType> find(String type, String version);
}
