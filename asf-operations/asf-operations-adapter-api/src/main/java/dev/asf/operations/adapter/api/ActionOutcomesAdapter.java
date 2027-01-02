package dev.asf.operations.adapter.api;

import dev.asf.operations.api.ActionOutcomes;
import dev.asf.operations.core.ActionDetails;
import dev.asf.operations.core.application.findactionoutcome.FindActionOutcomeQuery;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

public class ActionOutcomesAdapter implements ActionOutcomes {

    private final QueryBus queries;

    public ActionOutcomesAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<Outcome> find(UUID incidentId, Set<String> users) {
        DomainQueryResponse<ActionDetails> response = queries.push(new FindActionOutcomeQuery(incidentId, users));
        if (!response.isSuccess()) {
            return Optional.empty();
        }
        var found = response.getResponse();
        return Optional.of(new Outcome(
                found.repository(), found.project(), found.action(), found.state(), found.tell()));
    }
}
