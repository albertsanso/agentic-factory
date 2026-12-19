package dev.asf.knowledge.persistence.artifacttype;

import dev.asf.knowledge.core.domain.model.ArtifactType;
import dev.asf.knowledge.core.domain.port.ArtifactTypeRepository;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ArtifactTypeRepositoryJpa implements ArtifactTypeRepository {

    private final ArtifactTypeRepositoryHelper helper;

    ArtifactTypeRepositoryJpa(ArtifactTypeRepositoryHelper helper) {
        this.helper = helper;
    }

    @Override
    public Optional<ArtifactType> find(String type, String version) {
        return helper.findById(new ArtifactTypeKey(type, version))
                .map(row -> new ArtifactType(row.key.type(), row.key.version(), row.schema, row.contentHash));
    }

    @Override
    @Transactional
    public void insertIfAbsent(ArtifactType type) {
        helper.insertIfAbsent(type.type(), type.version(), type.schema(), type.contentHash());
    }
}
