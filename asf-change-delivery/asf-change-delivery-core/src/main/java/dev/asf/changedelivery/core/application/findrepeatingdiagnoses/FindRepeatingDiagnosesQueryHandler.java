package dev.asf.changedelivery.core.application.findrepeatingdiagnoses;

import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRepeatingDiagnosesQueryHandler
        extends DomainQueryHandler<FindRepeatingDiagnosesQuery, List<WorkItemId>> {

    private final DiagnosisRepository diagnoses;

    public FindRepeatingDiagnosesQueryHandler(DiagnosisRepository diagnoses) {
        this.diagnoses = diagnoses;
    }

    @Override
    public DomainQueryResponse<List<WorkItemId>> handle(FindRepeatingDiagnosesQuery query) {
        return DomainQueryResponse.sucessResponse(diagnoses.findRepeating());
    }
}
