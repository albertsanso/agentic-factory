package dev.asf.knowledge.adapter.api;

import dev.asf.knowledge.api.ArtifactType;
import dev.asf.knowledge.api.ArtifactTypes;
import dev.asf.knowledge.core.application.findartifacttype.FindArtifactTypeQuery;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link ArtifactTypes} to other contexts in the same process. */
public class ArtifactTypesAdapter implements ArtifactTypes {

    private final QueryBus queries;

    public ArtifactTypesAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<ArtifactType> find(String type, String version) {
        DomainQueryResponse<dev.asf.knowledge.core.domain.model.ArtifactType> response =
                queries.push(new FindArtifactTypeQuery(type, version));
        return response.isSuccess()
                ? Optional.of(new ArtifactType(
                        response.getResponse().type(),
                        response.getResponse().version(),
                        response.getResponse().schema()))
                : Optional.empty();
    }
}
