package dev.asf.changedelivery.core.application.findreleaserecord;

import dev.asf.changedelivery.core.Deployments;
import dev.asf.changedelivery.core.ReleaseRecord;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReleaseRecordQueryHandler extends DomainQueryHandler<FindReleaseRecordQuery, ReleaseRecord> {

    private final ReleaseRepository releases;
    private final Projects projects;
    private final Workflows workflows;

    private final DeploymentRepository deployments;

    public FindReleaseRecordQueryHandler(
            ReleaseRepository releases, Projects projects, Workflows workflows, DeploymentRepository deployments) {
        this.deployments = deployments;
        this.releases = releases;
        this.projects = projects;
        this.workflows = workflows;
    }

    @Override
    public DomainQueryResponse<ReleaseRecord> handle(FindReleaseRecordQuery query) {
        var all = releases.all(query.project());
        var has = !all.isEmpty() || projects.find(query.project())
                .flatMap(project -> workflows.find(project.workflow()))
                .map(workflow -> workflow.release() != null)
                .orElse(false);
        var record = all.stream()
                .filter(release -> release.state() != ReleaseState.CANCELLED)
                .filter(release -> release.workItems().contains(query.workItemId()))
                .findFirst()
                .map(release -> {
                    // What was submitted decides only while the release waits or is signed.
                    var submission = release.state() == ReleaseState.DRAFT
                            ? null
                            : release.submission().orElse(null);
                    return new ReleaseRecord(
                            true, release.number(), release.version(), release.state(),
                            submission == null ? null : submission.digest(),
                            submission == null ? List.of() : submission.decisions(),
                            deployed(release, query));
                })
                .orElseGet(() -> new ReleaseRecord(has, null, null, null, null, List.of(), List.of()));
        return DomainQueryResponse.sucessResponse(record);
    }

    /** Those of the repository that the release holds the work item in. */
    private List<ReleaseRecord.Deployed> deployed(Release release, FindReleaseRecordQuery query) {
        var repositories = release.ranges().stream()
                .filter(range -> range.contents() != null && range.contents().work().stream()
                        .anyMatch(work -> work.workItemId().equals(query.workItemId())))
                .map(ReleaseRange::repository)
                .toList();
        return Deployments.of(deployments, release).stream()
                .filter(one -> repositories.contains(one.repository()))
                .map(one -> new ReleaseRecord.Deployed(one.environment(), one.at(), one.reportedBy()))
                .toList();
    }
}
