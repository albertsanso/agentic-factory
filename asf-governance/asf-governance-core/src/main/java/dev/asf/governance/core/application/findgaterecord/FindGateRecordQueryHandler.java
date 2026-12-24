package dev.asf.governance.core.application.findgaterecord;

import dev.asf.governance.core.GateHistory;
import dev.asf.governance.core.GateHistory.DecidedGate;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import java.util.Comparator;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindGateRecordQueryHandler extends DomainQueryHandler<FindGateRecordQuery, GateHistory> {

    private final RiskAssessmentRepository assessments;
    private final GateRepository gates;

    public FindGateRecordQueryHandler(RiskAssessmentRepository assessments, GateRepository gates) {
        this.assessments = assessments;
        this.gates = gates;
    }

    @Override
    public DomainQueryResponse<GateHistory> handle(FindGateRecordQuery query) {
        var assessment = assessments.latest(query.workItemId()).orElse(null);
        var decided = gates.findByWorkItem(query.workItemId()).stream()
                .filter(gate -> !gate.decisions().isEmpty())
                .sorted(Comparator.comparing(gate -> gate.openedAt()))
                .map(gate -> new DecidedGate(gate.stage(), gate.subject(), gate.tier(), gate.openedAt(), gate.decisions()))
                .toList();
        return assessment == null && decided.isEmpty()
                ? DomainQueryResponse.failResponse(null)
                : DomainQueryResponse.sucessResponse(new GateHistory(assessment, decided));
    }
}
