package dev.asf.agentexecution.core.application.checkagentversion;

import dev.asf.agentexecution.core.VersionDrafts;
import dev.asf.agentexecution.core.VersionPreview;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class CheckAgentVersionQueryHandler extends DomainQueryHandler<CheckAgentVersionQuery, VersionPreview> {

    private final VersionDrafts drafts;

    public CheckAgentVersionQueryHandler(VersionDrafts drafts) {
        this.drafts = drafts;
    }

    @Override
    public DomainQueryResponse<VersionPreview> handle(CheckAgentVersionQuery query) {
        return drafts.draft(query.role(), query.base(), query.changes())
                .map(draft -> DomainQueryResponse.sucessResponse(new VersionPreview(
                        query.role(),
                        draft.base().toString(),
                        draft.number().toString(),
                        draft.changed(),
                        draft.additionalTools(),
                        draft.same() == null ? null : draft.same().toString(),
                        draft.problems())))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
