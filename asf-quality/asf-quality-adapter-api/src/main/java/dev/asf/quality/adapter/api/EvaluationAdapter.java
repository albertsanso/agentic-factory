package dev.asf.quality.adapter.api;

import dev.asf.quality.api.AgentEvaluations;
import dev.asf.quality.core.application.findstanding.FindStandingQuery;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link AgentEvaluations} to agent execution in the same process. */
public class EvaluationAdapter implements AgentEvaluations {

    private final QueryBus queries;

    public EvaluationAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Standing standing(String role, String version, String released) {
        DomainQueryResponse<dev.asf.quality.core.Standing> response =
                queries.push(new FindStandingQuery(role, version, released));
        var standing = response.getResponse();
        return new Standing(standing.hasSuite(), standing.evaluated(), standing.passed(), standing.reason());
    }
}
