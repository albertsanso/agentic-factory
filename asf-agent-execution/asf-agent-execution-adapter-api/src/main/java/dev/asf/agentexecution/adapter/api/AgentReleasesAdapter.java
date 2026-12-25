package dev.asf.agentexecution.adapter.api;

import dev.asf.agentexecution.api.AgentReleases;
import dev.asf.agentexecution.core.AgentRoleStatus;
import dev.asf.agentexecution.core.application.findagents.FindAgentsQuery;
import dev.asf.agentexecution.core.application.findversionrefusal.FindVersionRefusalQuery;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link AgentReleases} to quality in the same process. */
public class AgentReleasesAdapter implements AgentReleases {

    private final QueryBus queries;

    public AgentReleasesAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<String> released(String role) {
        return role(role).map(AgentRoleStatus::released);
    }

    @Override
    public Optional<String> whyNotUsable(String role, String version) {
        DomainQueryResponse<Optional<String>> response = queries.push(new FindVersionRefusalQuery(role, version));
        return response.getResponse();
    }

    private Optional<AgentRoleStatus> role(String role) {
        DomainQueryResponse<List<AgentRoleStatus>> response = queries.push(new FindAgentsQuery());
        return response.getResponse().stream().filter(status -> status.role().equals(role)).findFirst();
    }
}
