package dev.asf.knowledge.persistence.artifacttype;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface ArtifactTypeRepositoryHelper extends JpaRepository<ArtifactTypeJPA, ArtifactTypeKey> {

    @Modifying
    @Query(nativeQuery = true, value = """
            insert into knowledge.artifact_type (type, version, schema, content_hash)
            values (:type, :version, :schema, :contentHash)
            on conflict do nothing""")
    void insertIfAbsent(String type, String version, String schema, String contentHash);
}
