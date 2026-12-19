package dev.asf.knowledge.persistence.artifact;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code knowledge.artifact}. Rows are inserted by a native query and never updated. */
@Entity
@Table(name = "artifact", schema = "knowledge")
class ArtifactJPA {

    @Id
    UUID id;

    @Column(name = "seq", insertable = false, updatable = false)
    long seq;

    @Column(name = "work_item_id", nullable = false)
    UUID workItemId;

    @Column(name = "stage", nullable = false)
    String stage;

    @Column(name = "type", nullable = false)
    String type;

    @Column(name = "version", nullable = false)
    int version;

    @Column(name = "run_id")
    UUID runId;

    @Column(name = "attempt", nullable = false)
    int attempt;

    @Column(name = "schema_version", nullable = false)
    String schemaVersion;

    @Column(name = "sha256", nullable = false)
    String sha256;

    @Column(name = "size", nullable = false)
    long size;

    @Column(name = "attributes", nullable = false)
    String attributes;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;
}
