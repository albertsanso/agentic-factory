package dev.asf.knowledge.core.application.findworkitemartifacts;

import dev.asf.knowledge.core.ArtifactDetails;
import dev.asf.knowledge.core.StoredArtifact;
import dev.asf.knowledge.core.domain.port.ArtifactContent;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkItemArtifactsQueryHandler
        extends DomainQueryHandler<FindWorkItemArtifactsQuery, List<StoredArtifact>> {

    private final ArtifactRepository artifacts;
    private final ArtifactContent contents;

    public FindWorkItemArtifactsQueryHandler(ArtifactRepository artifacts, ArtifactContent contents) {
        this.artifacts = artifacts;
        this.contents = contents;
    }

    @Override
    public DomainQueryResponse<List<StoredArtifact>> handle(FindWorkItemArtifactsQuery query) {
        return DomainQueryResponse.sucessResponse(artifacts.all(query.workItemId(), query.types()).stream()
                .map(artifact -> new StoredArtifact(
                        ArtifactDetails.of(artifact), contents.get(artifact.sha256()).orElseThrow()))
                .toList());
    }
}
