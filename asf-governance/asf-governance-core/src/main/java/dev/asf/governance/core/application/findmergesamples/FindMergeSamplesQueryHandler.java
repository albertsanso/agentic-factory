package dev.asf.governance.core.application.findmergesamples;

import dev.asf.governance.core.MergeSampleDetails;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindMergeSamplesQueryHandler
        extends DomainQueryHandler<FindMergeSamplesQuery, List<MergeSampleDetails>> {

    private final MergeSampleRepository samples;
    private final Approvers approvers;
    private final Projects projects;

    public FindMergeSamplesQueryHandler(MergeSampleRepository samples, Approvers approvers, Projects projects) {
        this.samples = samples;
        this.approvers = approvers;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<List<MergeSampleDetails>> handle(FindMergeSamplesQuery query) {
        var access = projects.accessOf(query.user());
        return DomainQueryResponse.sucessResponse(samples.findWaiting().stream()
                .filter(sample -> access.allows(sample.project()))
                .map(sample -> MergeSampleDetails.of(
                        sample, query.user(), approvers.rolesOf(query.user(), sample.workItemId())))
                .toList());
    }
}
