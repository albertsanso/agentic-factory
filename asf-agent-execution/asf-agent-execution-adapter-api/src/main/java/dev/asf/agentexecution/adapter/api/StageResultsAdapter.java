package dev.asf.agentexecution.adapter.api;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.agentexecution.core.StageResultsReport;
import dev.asf.agentexecution.core.application.findpreviouschanges.FindPreviousChangesQuery;
import dev.asf.agentexecution.core.application.findstageresults.FindStageResultsQuery;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.platform.kernel.RunId;
import java.util.Optional;
import dev.asf.platform.kernel.WorkItemId;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link StageResults} to other contexts in the same process. */
public class StageResultsAdapter implements StageResults {

    private final QueryBus queries;

    public StageResultsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<CodeChange> previousChange(WorkItemId workItemId, String stage, RunId current) {
        DomainQueryResponse<RunChanges> response =
                queries.push(new FindPreviousChangesQuery(workItemId, stage, current));
        return Optional.ofNullable(response.getResponse())
                .map(changes -> new CodeChange(changes.baseCommit(), changes.patch(), changes.threeWay()));
    }

    @Override
    public Results of(WorkItemId workItemId) {
        DomainQueryResponse<StageResultsReport> response = queries.push(new FindStageResultsQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The results of work item " + workItemId.value() + " cannot be read");
        }
        var report = response.getResponse();
        return new Results(
                report.changes().map(changes -> new CodeChange(changes.baseCommit(), changes.patch(), changes.threeWay())),
                report.reports().stream()
                        .map(r -> new StageOutput(r.stage(), r.agentRole(), r.output(), r.defectsFound()))
                        .toList(),
                report.claim().map(claim -> new RiskClaim(claim.tier(), claim.reason())));
    }
}
