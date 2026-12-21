package dev.asf.knowledge.core.application.findartifactversions;

import dev.asf.knowledge.core.ArtifactDetails;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindArtifactVersionsQueryHandler extends DomainQueryHandler<FindArtifactVersionsQuery, List<ArtifactDetails>> {

    private final ArtifactRepository artifacts;

    public FindArtifactVersionsQueryHandler(ArtifactRepository artifacts) {
        this.artifacts = artifacts;
    }

    @Override
    public DomainQueryResponse<List<ArtifactDetails>> handle(FindArtifactVersionsQuery query) {
        return DomainQueryResponse.sucessResponse(
                artifacts.versions(query.workItemId(), query.stage(), query.type()).stream()
                        .map(ArtifactDetails::of)
                        .toList());
    }
}
