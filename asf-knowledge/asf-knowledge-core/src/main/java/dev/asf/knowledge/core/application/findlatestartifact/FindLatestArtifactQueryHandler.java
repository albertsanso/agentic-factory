package dev.asf.knowledge.core.application.findlatestartifact;

import dev.asf.knowledge.core.ArtifactDetails;
import dev.asf.knowledge.core.StoredArtifact;
import dev.asf.knowledge.core.domain.port.ArtifactContent;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindLatestArtifactQueryHandler extends DomainQueryHandler<FindLatestArtifactQuery, StoredArtifact> {

    private final ArtifactRepository artifacts;
    private final ArtifactContent contents;

    public FindLatestArtifactQueryHandler(ArtifactRepository artifacts, ArtifactContent contents) {
        this.artifacts = artifacts;
        this.contents = contents;
    }

    @Override
    public DomainQueryResponse<StoredArtifact> handle(FindLatestArtifactQuery query) {
        return artifacts
                .latest(query.workItemId(), query.type())
                .map(artifact -> new StoredArtifact(
                        ArtifactDetails.of(artifact),
                        query.withContent() ? contents.get(artifact.sha256()).orElseThrow() : null))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
