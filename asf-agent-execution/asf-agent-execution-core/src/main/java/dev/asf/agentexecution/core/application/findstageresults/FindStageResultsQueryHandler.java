package dev.asf.agentexecution.core.application.findstageresults;

import dev.asf.agentexecution.core.StageResultsReport;
import dev.asf.agentexecution.core.domain.model.StageReport;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import java.util.LinkedHashMap;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindStageResultsQueryHandler extends DomainQueryHandler<FindStageResultsQuery, StageResultsReport> {

    private final RunRepository repository;

    public FindStageResultsQueryHandler(RunRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainQueryResponse<StageResultsReport> handle(FindStageResultsQuery query) {
        return DomainQueryResponse.sucessResponse(new StageResultsReport(
                repository.changes(query.workItemId()),
                latest(repository.outputs(query.workItemId())),
                repository.highestRiskClaim(query.workItemId())));
    }

    /** The last report of each stage, in the order in which these were written. */
    private static List<StageReport> latest(List<StageReport> oldestFirst) {
        var byStage = new LinkedHashMap<String, StageReport>();
        for (var report : oldestFirst) {
            byStage.remove(report.stage());
            byStage.put(report.stage(), report);
        }
        return List.copyOf(byStage.values());
    }
}
