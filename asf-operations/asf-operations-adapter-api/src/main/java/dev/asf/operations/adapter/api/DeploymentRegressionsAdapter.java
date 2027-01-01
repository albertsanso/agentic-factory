package dev.asf.operations.adapter.api;

import dev.asf.operations.api.DeploymentRegressions;
import dev.asf.operations.core.RegressionDetails;
import dev.asf.operations.core.application.findregression.FindRegressionQuery;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

public class DeploymentRegressionsAdapter implements DeploymentRegressions {

    private final QueryBus queries;

    public DeploymentRegressionsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<Regression> find(UUID checkId, Set<String> users) {
        DomainQueryResponse<RegressionDetails> response = queries.push(new FindRegressionQuery(checkId, users));
        if (!response.isSuccess()) {
            return Optional.empty();
        }
        var found = response.getResponse();
        return Optional.of(new Regression(
                found.repository(), found.project(), found.commit(), found.deployedAt(), found.signals(),
                found.tell()));
    }
}
