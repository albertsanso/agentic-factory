package dev.asf.knowledge.persistence.artifacttype;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Table;

/** Row of {@code knowledge.artifact_type}. */
@Entity
@Table(name = "artifact_type", schema = "knowledge")
class ArtifactTypeJPA {

    @EmbeddedId
    ArtifactTypeKey key;

    @Column(name = "schema", nullable = false)
    String schema;

    @Column(name = "content_hash", nullable = false)
    String contentHash;
}
