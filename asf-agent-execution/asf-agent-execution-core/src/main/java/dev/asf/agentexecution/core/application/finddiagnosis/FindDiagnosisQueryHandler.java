package dev.asf.agentexecution.core.application.finddiagnosis;

import dev.asf.agentexecution.core.DiagnosisDetails;
import dev.asf.agentexecution.core.Diagnoses;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindDiagnosisQueryHandler extends DomainQueryHandler<FindDiagnosisQuery, DiagnosisDetails> {

    private final Diagnoses diagnoses;

    public FindDiagnosisQueryHandler(Diagnoses diagnoses) {
        this.diagnoses = diagnoses;
    }

    @Override
    public DomainQueryResponse<DiagnosisDetails> handle(FindDiagnosisQuery query) {
        return DomainQueryResponse.sucessResponse(diagnoses.latest(query.workItemId()).orElse(null));
    }
}
