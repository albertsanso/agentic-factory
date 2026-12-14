package dev.asf.orchestrator.core.application.chooseaction;

import dev.asf.orchestrator.core.WorkflowInterpreter;
import dev.asf.orchestrator.core.domain.model.Action;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class ChooseActionQueryHandler extends DomainQueryHandler<ChooseActionQuery, Action> {

    @Override
    public DomainQueryResponse<Action> handle(ChooseActionQuery query) {
        return DomainQueryResponse.sucessResponse(
                new WorkflowInterpreter(query.workflow()).next(query.trigger()));
    }
}
