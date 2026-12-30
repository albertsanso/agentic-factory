package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.OpenPoint;
import dev.asf.changedelivery.core.domain.model.OpenPoint.Kind;
import dev.asf.changedelivery.core.domain.model.ReleaseBuild;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** What holds the sign-off of a release, each point named. It asks nothing and changes nothing. */
public final class ReleaseReadiness {

    private ReleaseReadiness() {}

    /** With {@code auditPack}, work without a requirement or an urgent reason needs a statement too. */
    public static List<OpenPoint> open(
            boolean reading,
            List<ReleaseRange> ranges,
            List<ReleaseItem> items,
            List<Statement> statements,
            boolean auditPack) {
        if (reading) {
            return List.of(new OpenPoint("reading", Kind.READING, "The commits are still being read"));
        }
        var open = new ArrayList<OpenPoint>();
        for (var range : ranges) {
            range(range, open);
        }
        if (ranges.stream().allMatch(range -> range.nothingNew())) {
            open.add(new OpenPoint("nothing", Kind.NOTHING_NEW, "Nothing was merged since the last release"));
        }
        for (var item : items) {
            for (var criterion : item.criteria()) {
                if (!criterion.covered()) {
                    open.add(new OpenPoint(
                            criterionKey(item, criterion.id()),
                            Kind.UNTESTED_CRITERION,
                            "No passing test covers the criterion %s of the work item %s"
                                    .formatted(criterion.id(), item.workItemId().value())));
                }
            }
            if (auditPack && item.requirement() == null && item.urgentReason() == null) {
                open.add(new OpenPoint(
                        "reason:" + item.workItemId().value(),
                        Kind.NO_REASON,
                        "The work item %s has no requirement and no urgent reason"
                                .formatted(item.workItemId().value())));
            }
        }
        var stated = statements.stream()
                .flatMap(statement -> statement.covers().stream())
                .collect(Collectors.toSet());
        open.removeIf(point -> point.kind().statable() && stated.contains(point.key()));
        return List.copyOf(open);
    }

    public static String criterionKey(ReleaseItem item, String criterion) {
        return "criterion:%s:%s".formatted(item.workItemId().value(), criterion);
    }

    public static String outsideKey(String repository, ReleaseContents.Outside change) {
        return "outside:%s:%s"
                .formatted(repository, change.pullRequest() == null ? change.commit() : "#" + change.pullRequest());
    }

    private static void range(ReleaseRange range, List<OpenPoint> open) {
        var repository = range.repository();
        if (range.problem() != null || range.contents() == null) {
            open.add(new OpenPoint(
                    "read:" + repository,
                    Kind.UNREADABLE,
                    "'%s' could not be read: %s".formatted(repository, range.problem())));
            return;
        }
        if (range.nothingNew()) {
            return;
        }
        for (var item : range.contents().unrecorded()) {
            open.add(new OpenPoint(
                    "unrecorded:" + item.value(),
                    Kind.UNRECORDED_MERGE,
                    "The merge of the work item %s is not recorded yet: read the release again"
                            .formatted(item.value())));
        }
        for (var change : range.contents().outside()) {
            open.add(new OpenPoint(
                    outsideKey(repository, change),
                    Kind.OUTSIDE_CHANGE,
                    "%s of '%s' did not come from a work item".formatted(
                            change.pullRequest() == null
                                    ? "The commit " + change.commit()
                                    : "The pull request #" + change.pullRequest(),
                            repository)));
        }
        var build = range.build();
        if (build == null || build.state().holds()) {
            open.add(new OpenPoint("build:" + repository, Kind.BUILD, build(repository, range.head(), build)));
        }
    }

    private static String build(String repository, String commit, ReleaseBuild build) {
        if (build == null) {
            return "The build of '%s' at %s was not looked at yet".formatted(repository, commit);
        }
        if (build.state() == ReleaseBuild.State.RUNNING) {
            return "The build of '%s' at %s still runs".formatted(repository, commit);
        }
        return "The build of '%s' at %s is broken: %s"
                .formatted(repository, commit, String.join(", ", build.failed()));
    }
}
