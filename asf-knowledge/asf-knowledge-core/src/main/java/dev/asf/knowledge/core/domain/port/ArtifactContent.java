package dev.asf.knowledge.core.domain.port;

import java.util.Optional;

/** The bytes of artifacts, addressed by their SHA-256. The same bytes are kept once. */
public interface ArtifactContent {

    /** Does nothing if the content is there. */
    void put(String sha256, byte[] content);

    Optional<byte[]> get(String sha256);
}
