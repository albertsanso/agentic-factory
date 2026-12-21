package dev.asf.knowledge.core.application.findartifact;

import dev.asf.knowledge.core.ArtifactDetails;
import dev.asf.knowledge.core.StoredArtifact;
import dev.asf.knowledge.core.domain.port.ArtifactContent;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindArtifactQueryHandler extends DomainQueryHandler<FindArtifactQuery, StoredArtifact> {

    private final ArtifactRepository artifacts;
    private final ArtifactContent contents;

    public FindArtifactQueryHandler(ArtifactRepository artifacts, ArtifactContent contents) {
        this.artifacts = artifacts;
        this.contents = contents;
    }

    @Override
    public DomainQueryResponse<StoredArtifact> handle(FindArtifactQuery query) {
        return artifacts
                .find(query.artifactId())
                .map(artifact -> new StoredArtifact(ArtifactDetails.of(artifact), contents.get(artifact.sha256()).orElseThrow()))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
