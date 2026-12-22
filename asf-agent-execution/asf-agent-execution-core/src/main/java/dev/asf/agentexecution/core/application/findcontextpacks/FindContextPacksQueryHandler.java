package dev.asf.agentexecution.core.application.findcontextpacks;

import dev.asf.agentexecution.core.RecordedContextPack;
import dev.asf.agentexecution.core.domain.port.ContextPackRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindContextPacksQueryHandler extends DomainQueryHandler<FindContextPacksQuery, List<RecordedContextPack>> {

    private final ContextPackRepository packs;

    public FindContextPacksQueryHandler(ContextPackRepository packs) {
        this.packs = packs;
    }

    @Override
    public DomainQueryResponse<List<RecordedContextPack>> handle(FindContextPacksQuery query) {
        return DomainQueryResponse.sucessResponse(packs.ofWorkItem(query.workItemId()));
    }
}
