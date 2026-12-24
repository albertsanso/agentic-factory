package dev.asf.agentexecution.adapter.api;

import dev.asf.agentexecution.api.RunHistory;
import dev.asf.agentexecution.core.RunHistoryReport;
import dev.asf.agentexecution.core.application.findrunhistory.FindRunHistoryQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link RunHistory} to other contexts in the same process. */
public class RunHistoryAdapter implements RunHistory {

    private final QueryBus queries;

    public RunHistoryAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public List<RunRecord> of(WorkItemId workItemId) {
        DomainQueryResponse<RunHistoryReport> response = queries.push(new FindRunHistoryQuery(workItemId));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The runs of work item " + workItemId.value() + " cannot be read");
        }
        return response.getResponse().runs().stream()
                .map(run -> new RunRecord(
                        run.runId(),
                        run.stage(),
                        run.agentRole(),
                        run.agentVersion(),
                        run.status(),
                        run.attempts(),
                        run.requestedAt(),
                        run.modelCalls().stream()
                                .map(call -> new ModelCallRecord(
                                        call.callId(), call.answeredAt(), call.models(), call.contentStored()))
                                .toList(),
                        run.toolCalls().stream()
                                .map(call -> new ToolCallRecord(
                                        call.attempt(),
                                        call.tool(),
                                        call.admittedAt(),
                                        call.decision(),
                                        call.reason(),
                                        call.outcome(),
                                        call.argumentsSha256(),
                                        call.resultSha256()))
                                .toList(),
                        run.artifacts().stream()
                                .map(artifact -> new ArtifactRecord(
                                        artifact.id(),
                                        artifact.type(),
                                        artifact.version(),
                                        artifact.attempt(),
                                        artifact.sha256(),
                                        artifact.size(),
                                        artifact.createdAt()))
                                .toList(),
                        run.task(),
                        run.resolvesConflict()))
                .toList();
    }
}
