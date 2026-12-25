package dev.asf.agentexecution.core.application.findversionrefusal;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindVersionRefusalQueryHandler extends DomainQueryHandler<FindVersionRefusalQuery, Optional<String>> {

    private final PublishedVersions versions;

    public FindVersionRefusalQueryHandler(PublishedVersions versions) {
        this.versions = versions;
    }

    @Override
    public DomainQueryResponse<Optional<String>> handle(FindVersionRefusalQuery query) {
        var published = find(query);
        return DomainQueryResponse.sucessResponse(published.isEmpty()
                ? Optional.of("There is no published version %s@%s".formatted(query.role(), query.version()))
                : published.get().whyNotUsable());
    }

    private Optional<PublishedVersion> find(FindVersionRefusalQuery query) {
        try {
            return versions.find(query.role(), AgentVersionNumber.parse(query.version()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
