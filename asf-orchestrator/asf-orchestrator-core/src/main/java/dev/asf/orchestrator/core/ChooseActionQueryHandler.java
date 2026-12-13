package dev.asf.orchestrator.core;

import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class ChooseActionQueryHandler extends DomainQueryHandler<ChooseActionQuery, Action> {

    private final WorkflowInterpreter interpreter;

    public ChooseActionQueryHandler(WorkflowInterpreter interpreter) {
        this.interpreter = interpreter;
    }

    @Override
    public DomainQueryResponse<Action> handle(ChooseActionQuery query) {
        return DomainQueryResponse.sucessResponse(interpreter.next(query.trigger()));
    }
}
