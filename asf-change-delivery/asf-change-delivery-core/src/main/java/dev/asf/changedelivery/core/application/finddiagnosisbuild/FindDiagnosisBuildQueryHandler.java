package dev.asf.changedelivery.core.application.finddiagnosisbuild;

import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.BuildDetails;
import dev.asf.changedelivery.core.DiagnosisDetails;
import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindDiagnosisBuildQueryHandler
        extends DomainQueryHandler<FindDiagnosisBuildQuery, DiagnosisDetails> {

    private final DiagnosisRepository diagnoses;
    private final BuildFailureRepository failures;
    private final StageResults stageResults;

    public FindDiagnosisBuildQueryHandler(
            DiagnosisRepository diagnoses, BuildFailureRepository failures, StageResults stageResults) {
        this.diagnoses = diagnoses;
        this.failures = failures;
        this.stageResults = stageResults;
    }

    @Override
    public DomainQueryResponse<DiagnosisDetails> handle(FindDiagnosisBuildQuery query) {
        return diagnoses.find(query.workItemId())
                .map(this::details)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private DiagnosisDetails details(BuildDiagnosis diagnosis) {
        var failure = failures.find(diagnosis.github(), diagnosis.commit()).orElse(null);
        var build = diagnosis.build();
        List<BuildDetails.Check> checks = build != null
                ? build.checks().stream().map(c -> new BuildDetails.Check(c.name(), c.url())).toList()
                : failure == null ? List.of() : BuildDetails.from(failure, null).checks();
        return new DiagnosisDetails(
                diagnosis.repository(),
                diagnosis.commit(),
                diagnosis.number(),
                diagnosis.url(),
                diagnosis.branch(),
                diagnosis.state().name(),
                build != null ? build.repeated() : failure != null && failure.repeated(),
                checks,
                build,
                stageResults.diagnosis(diagnosis.workItemId()).orElse(null),
                diagnosis.commentUrl(),
                diagnosis.reason());
    }
}
