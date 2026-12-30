package dev.asf.changedelivery.core.application.findreleaserecord;

import dev.asf.changedelivery.core.ReleaseRecord;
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

    public FindReleaseRecordQueryHandler(ReleaseRepository releases, Projects projects, Workflows workflows) {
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
                            submission == null ? List.of() : submission.decisions());
                })
                .orElseGet(() -> new ReleaseRecord(has, null, null, null, null, List.of()));
        return DomainQueryResponse.sucessResponse(record);
    }
}
