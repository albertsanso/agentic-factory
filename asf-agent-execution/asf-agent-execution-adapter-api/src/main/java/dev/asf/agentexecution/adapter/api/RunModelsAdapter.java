package dev.asf.agentexecution.adapter.api;

import dev.asf.agentexecution.api.RunModels;
import dev.asf.agentexecution.core.RunModel;
import dev.asf.agentexecution.core.application.findrunmodel.FindRunModelQuery;
import dev.asf.platform.kernel.RunId;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link RunModels} to other contexts in the same process. */
public class RunModelsAdapter implements RunModels {

    private final QueryBus queries;

    public RunModelsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<Model> ofRun(RunId id) {
        DomainQueryResponse<RunModel> response = queries.push(new FindRunModelQuery(id));
        return response.isSuccess()
                ? Optional.of(new Model(response.getResponse().model(), response.getResponse().effort()))
                : Optional.empty();
    }
}
