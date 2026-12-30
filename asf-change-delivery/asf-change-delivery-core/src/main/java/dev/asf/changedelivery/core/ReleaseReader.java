package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.OpenPoint;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseDraft;
import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.ReleaseDraftRepository;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import java.util.List;
import java.util.TreeSet;

/** Turns a release into what people see of it. */
public class ReleaseReader {

    private final Projects projects;
    private final Workflows workflows;
    private final ReleaseEvidence evidence;

    private final ReleaseDraftRepository drafts;

    public ReleaseReader(
            Projects projects, Workflows workflows, ReleaseEvidence evidence, ReleaseDraftRepository drafts) {
        this.drafts = drafts;
        this.projects = projects;
        this.workflows = workflows;
        this.evidence = evidence;
    }

    /** With what is known of its work items and what holds its sign-off. */
    public ReleaseDetails of(Release release) {
        var items = evidence.of(release);
        var open = release.state() == ReleaseState.DRAFT
                ? ReleaseReadiness.open(
                        release.reading(), release.ranges(), items, release.statements(), auditPack(release))
                : List.<OpenPoint>of();
        var changes = ReleaseChanges.of(release.ranges(), items);
        var draft = drafts.latest(release.project(), release.number())
                .map(found -> draft(release, found))
                .orElse(null);
        return details(release, items, open, changes, draft);
    }

    /** For a list: without what has to be asked of other contexts. */
    public ReleaseDetails summary(Release release) {
        return details(release, List.of(), List.of(), null, null);
    }

    /** By the rules that the project has now: submitting asks the same ones. */
    private boolean auditPack(Release release) {
        return projects.find(release.project())
                .flatMap(project -> workflows.find(project.workflow()))
                .map(workflow -> workflow.release() != null && workflow.release().auditPack())
                .orElse(false);
    }

    private static ReleaseDraftDetails draft(Release release, ReleaseDraft draft) {
        var missing = draft.state() == ReleaseDraft.State.READY
                ? release.workItems().stream().filter(id -> !draft.mentioned().contains(id)).toList()
                : List.<WorkItemId>of();
        return new ReleaseDraftDetails(
                draft.id(), draft.state().name(), draft.requestedBy(), draft.requestedAt(), draft.text(), missing,
                draft.failure());
    }

    private ReleaseDetails details(
            Release release,
            List<ReleaseItem> items,
            List<OpenPoint> open,
            ReleaseChanges changes,
            ReleaseDraftDetails draft) {
        var leftOut = new TreeSet<>(projects.repositoriesOf(release.project()));
        var ranges = release.ranges().stream().filter(range -> !range.nothingNew()).toList();
        ranges.stream().map(ReleaseRange::repository).forEach(leftOut::remove);
        var signOff = release.state() == ReleaseState.DRAFT || release.state() == ReleaseState.CANCELLED
                ? null
                : release.submission().orElse(null);
        return new ReleaseDetails(
                release.project(), release.number(), release.version(), release.state(), release.revision(),
                release.createdBy(), release.createdAt(), release.reading(), release.notes(), ranges,
                List.copyOf(leftOut), release.statements(), items, open, signOff, release.submissions(), changes, draft);
    }
}
