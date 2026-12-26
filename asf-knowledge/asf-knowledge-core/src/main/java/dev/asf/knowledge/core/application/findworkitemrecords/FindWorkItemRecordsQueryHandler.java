package dev.asf.knowledge.core.application.findworkitemrecords;

import dev.asf.knowledge.core.ArtifactDetails;
import dev.asf.knowledge.core.domain.port.ArtifactRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkItemRecordsQueryHandler
        extends DomainQueryHandler<FindWorkItemRecordsQuery, List<ArtifactDetails>> {

    private final ArtifactRepository artifacts;

    public FindWorkItemRecordsQueryHandler(ArtifactRepository artifacts) {
        this.artifacts = artifacts;
    }

    @Override
    public DomainQueryResponse<List<ArtifactDetails>> handle(FindWorkItemRecordsQuery query) {
        return DomainQueryResponse.sucessResponse(artifacts.all(query.workItemId(), query.types()).stream()
                .map(ArtifactDetails::of)
                .toList());
    }
}
