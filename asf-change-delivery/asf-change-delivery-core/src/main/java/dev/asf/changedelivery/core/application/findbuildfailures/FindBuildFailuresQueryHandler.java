package dev.asf.changedelivery.core.application.findbuildfailures;

import dev.asf.changedelivery.core.BuildDetails;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindBuildFailuresQueryHandler extends DomainQueryHandler<FindBuildFailuresQuery, List<BuildDetails>> {

    private static final int LIMIT = 100;

    private final DeliveryTargets targets;
    private final Projects projects;
    private final BuildFailureRepository failures;
    private final DiagnosisRepository diagnoses;

    public FindBuildFailuresQueryHandler(
            DeliveryTargets targets,
            Projects projects,
            BuildFailureRepository failures,
            DiagnosisRepository diagnoses) {
        this.diagnoses = diagnoses;
        this.targets = targets;
        this.projects = projects;
        this.failures = failures;
    }

    @Override
    public DomainQueryResponse<List<BuildDetails>> handle(FindBuildFailuresQuery query) {
        var target = targets.find(query.repository()).orElse(null);
        if (target == null
                || !projects.accessOf(query.user()).allows(projects.ofRepository(query.repository()).key())) {
            return DomainQueryResponse.failResponse(null);
        }
        return DomainQueryResponse.sucessResponse(
                failures.latest(target.github(), LIMIT).stream()
                        .map(failure -> BuildDetails.from(
                                failure, diagnoses.findByCommit(failure.github(), failure.commit()).orElse(null)))
                        .toList());
    }
}
