package dev.asf.agentexecution.core.application.findruncost;

import dev.asf.agentexecution.core.RunCostReport;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRunCostQueryHandler extends DomainQueryHandler<FindRunCostQuery, RunCostReport> {

    private final RunRepository runs;
    private final ModelCallRepository calls;

    public FindRunCostQueryHandler(RunRepository runs, ModelCallRepository calls) {
        this.runs = runs;
        this.calls = calls;
    }

    @Override
    public DomainQueryResponse<RunCostReport> handle(FindRunCostQuery query) {
        var run = runs.find(query.runId());
        if (run.isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        var workItemId = run.get().task().workItemId();
        return DomainQueryResponse.sucessResponse(new RunCostReport(
                workItemId,
                calls.costOfRun(query.runId()),
                calls.costOfWorkItem(workItemId),
                run.get().replayOf()));
    }
}
