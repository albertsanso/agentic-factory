package dev.asf.projectworkflow.core.application.findprojectdraft;

import dev.asf.projectworkflow.core.domain.model.ProjectDraft;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.ProjectDraftRepository;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProjectDraftQueryHandler extends DomainQueryHandler<FindProjectDraftQuery, ProjectDraft> {

    private final ProjectDraftRepository drafts;

    public FindProjectDraftQueryHandler(ProjectDraftRepository drafts) {
        this.drafts = drafts;
    }

    @Override
    public DomainQueryResponse<ProjectDraft> handle(FindProjectDraftQuery query) {
        return find(query.key())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private Optional<ProjectDraft> find(String key) {
        try {
            return drafts.find(new ProjectKey(key));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
