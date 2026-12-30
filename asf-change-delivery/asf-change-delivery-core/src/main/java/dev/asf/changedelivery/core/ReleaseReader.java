package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import java.util.TreeSet;

/** Turns a release into what people see of it. */
public class ReleaseReader {

    private final Projects projects;

    public ReleaseReader(Projects projects) {
        this.projects = projects;
    }

    public ReleaseDetails of(Release release) {
        var leftOut = new TreeSet<>(projects.repositoriesOf(release.project()));
        var ranges = release.ranges().stream().filter(range -> !range.nothingNew()).toList();
        ranges.stream().map(ReleaseRange::repository).forEach(leftOut::remove);
        return new ReleaseDetails(
                release.project(), release.number(), release.version(), release.state(), release.revision(),
                release.createdBy(), release.createdAt(), release.reading(), release.notes(), ranges,
                List.copyOf(leftOut), release.statements());
    }
}
