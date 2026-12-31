package dev.asf.changedelivery.adapter.api;

import dev.asf.changedelivery.api.ReleaseRecords;
import dev.asf.changedelivery.core.ReleaseRecord;
import dev.asf.changedelivery.core.application.findreleaserecord.FindReleaseRecordQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

public class ReleaseRecordsAdapter implements ReleaseRecords {

    private final QueryBus queries;

    public ReleaseRecordsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<WorkItemRelease> of(String project, WorkItemId workItemId) {
        var record = record(project, workItemId);
        return record.number() == null
                ? Optional.empty()
                : Optional.of(new WorkItemRelease(
                        record.number(), record.version(), record.state().name(), record.digest(),
                        record.decisions().stream()
                                .map(decision -> new Decision(
                                        decision.role(), decision.person(), decision.approved(), decision.decidedAt(),
                                        decision.signed()))
                                .toList(),
                        record.deployments().stream()
                                .map(one -> new Deployment(one.environment(), one.at(), one.reportedBy()))
                                .toList()));
    }

    @Override
    public boolean releases(String project) {
        return record(project, null).releases();
    }

    private ReleaseRecord record(String project, WorkItemId workItemId) {
        DomainQueryResponse<ReleaseRecord> response = queries.push(new FindReleaseRecordQuery(project, workItemId));
        return response.getResponse();
    }
}
