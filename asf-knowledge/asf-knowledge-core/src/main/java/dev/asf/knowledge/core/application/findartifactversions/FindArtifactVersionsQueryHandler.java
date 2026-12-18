package dev.asf.knowledge.core.application.findartifactversions;

import dev.asf.knowledge.core.domain.model.Artifact;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindArtifactVersionsQueryHandler extends DomainQueryHandler<FindArtifactVersionsQuery, List<Artifact>> {

    private final ArtifactRepository artifacts;

    public FindArtifactVersionsQueryHandler(ArtifactRepository artifacts) {
        this.artifacts = artifacts;
    }

    @Override
    public DomainQueryResponse<List<Artifact>> handle(FindArtifactVersionsQuery query) {
        return DomainQueryResponse.sucessResponse(
                artifacts.versions(query.workItemId(), query.stage(), query.type()));
    }
}
