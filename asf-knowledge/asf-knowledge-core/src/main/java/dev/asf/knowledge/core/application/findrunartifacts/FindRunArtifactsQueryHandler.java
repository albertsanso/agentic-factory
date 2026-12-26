package dev.asf.knowledge.core.application.findrunartifacts;

import dev.asf.knowledge.core.ArtifactDetails;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRunArtifactsQueryHandler extends DomainQueryHandler<FindRunArtifactsQuery, List<ArtifactDetails>> {

    private final ArtifactRepository artifacts;

    public FindRunArtifactsQueryHandler(ArtifactRepository artifacts) {
        this.artifacts = artifacts;
    }

    @Override
    public DomainQueryResponse<List<ArtifactDetails>> handle(FindRunArtifactsQuery query) {
        return DomainQueryResponse.sucessResponse(
                artifacts.ofRun(query.runId()).stream().map(ArtifactDetails::of).toList());
    }
}
