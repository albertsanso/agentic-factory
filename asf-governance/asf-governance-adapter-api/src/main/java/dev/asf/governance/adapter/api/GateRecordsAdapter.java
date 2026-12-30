package dev.asf.governance.adapter.api;

import dev.asf.governance.api.GateRecord;
import dev.asf.governance.api.GateRecords;
import dev.asf.governance.core.GateHistory;
import dev.asf.governance.core.application.findgaterecord.FindGateRecordQuery;
import dev.asf.governance.core.application.findopengate.FindOpenGateQuery;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.application.findreturnedwork.FindReturnedWorkQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link GateRecords} to other contexts in the same process. */
public class GateRecordsAdapter implements GateRecords {

    private final QueryBus queries;

    public GateRecordsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<GateRecord> find(WorkItemId workItemId) {
        DomainQueryResponse<GateHistory> response = queries.push(new FindGateRecordQuery(workItemId));
        return response.isSuccess() ? Optional.of(record(response.getResponse())) : Optional.empty();
    }

    @Override
    public Optional<OpenGate> openGate(WorkItemId workItemId) {
        DomainQueryResponse<dev.asf.governance.core.OpenGate> response =
                queries.push(new FindOpenGateQuery(workItemId));
        return response.isSuccess()
                ? Optional.of(new OpenGate(
                        response.getResponse().subject() == GateSubject.CHANGE, response.getResponse().changeDigest()))
                : Optional.empty();
    }

    @Override
    public Set<WorkItemId> returned(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<Set<WorkItemId>> response = queries.push(new FindReturnedWorkQuery(workItemIds));
        return response.getResponse();
    }

    private static GateRecord record(GateHistory history) {
        var assessment = history.assessment() == null
                ? null
                : new GateRecord.Assessment(
                        history.assessment().tier(),
                        history.assessment().risk().reasons().stream()
                                .map(r -> new GateRecord.Reason(r.rule(), r.tier(), r.files(), r.detail()))
                                .toList());
        return new GateRecord(
                assessment,
                history.gates().stream()
                        .map(gate -> new GateRecord.DecidedGate(
                                gate.stage(),
                                GateRecord.Subject.valueOf(gate.subject().name()),
                                gate.tier(),
                                gate.openedAt(),
                                gate.decisions().stream()
                                        .map(d -> new GateRecord.Decision(
                                                d.role(),
                                                d.approver(),
                                                d.approved(),
                                                d.comment(),
                                                d.changeDigest(),
                                                d.decidedAt(),
                                                d.meaning()))
                                        .toList()))
                        .toList());
    }
}
