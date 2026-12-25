package dev.asf.agentexecution.core.application.findagentversion;

import dev.asf.agentexecution.core.VersionDetails;
import dev.asf.agentexecution.core.VersionSettings;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAgentVersionQueryHandler extends DomainQueryHandler<FindAgentVersionQuery, VersionDetails> {

    private final PublishedVersions versions;

    public FindAgentVersionQueryHandler(PublishedVersions versions) {
        this.versions = versions;
    }

    @Override
    public DomainQueryResponse<VersionDetails> handle(FindAgentVersionQuery query) {
        return find(query)
                .map(published -> DomainQueryResponse.sucessResponse(new VersionDetails(
                        query.role(), VersionSettings.of(published), published.version().prompt())))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private Optional<PublishedVersion> find(FindAgentVersionQuery query) {
        try {
            return versions.find(query.role(), AgentVersionNumber.parse(query.version()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
