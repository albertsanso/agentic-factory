package dev.asf.knowledge.core.application.findartifacttype;

import dev.asf.knowledge.core.domain.model.ArtifactType;
import dev.asf.knowledge.core.domain.port.ArtifactTypeRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindArtifactTypeQueryHandler extends DomainQueryHandler<FindArtifactTypeQuery, ArtifactType> {

    private final ArtifactTypeRepository types;

    public FindArtifactTypeQueryHandler(ArtifactTypeRepository types) {
        this.types = types;
    }

    @Override
    public DomainQueryResponse<ArtifactType> handle(FindArtifactTypeQuery query) {
        return types.find(query.type(), query.version())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
