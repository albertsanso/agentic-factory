package dev.asf.changedelivery.core.application.preparerelease;

import dev.asf.changedelivery.core.ReleaseRefs;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** What can be refused without asking the platform is refused here; the commits are read afterwards. */
public class PrepareReleaseCommandHandler extends DomainCommandHandler<PrepareReleaseCommand> {

    private final ReleaseRepository releases;
    private final DeliveryTargets targets;
    private final Projects projects;
    private final Workflows workflows;
    private final Clock clock;

    public PrepareReleaseCommandHandler(
            ReleaseRepository releases,
            DeliveryTargets targets,
            Projects projects,
            Workflows workflows,
            Clock clock) {
        this.releases = releases;
        this.targets = targets;
        this.projects = projects;
        this.workflows = workflows;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(PrepareReleaseCommand command) {
        var key = command.project();
        var project = projects.find(key)
                .orElseThrow(() -> new ReleaseRefusedException(
                        ReleaseRefusedException.Reason.NOT_FOUND, "There is no such project"));
        if (project.key().equals(ProjectView.DEFAULT)) {
            throw ReleaseRefusedException.conflict("The default project has no releases");
        }
        if (workflows.find(project.workflow()).map(workflow -> workflow.release()).isEmpty()) {
            throw ReleaseRefusedException.conflict(
                    "%s says nothing about releases, so the project has none".formatted(project.workflow()));
        }
        var all = releases.all(key);
        all.stream().filter(release -> release.state().open()).findFirst().ifPresent(open -> {
            throw ReleaseRefusedException.conflict("Release %d (%s) is neither signed nor cancelled"
                    .formatted(open.number(), open.version()));
        });
        if (all.stream().anyMatch(release -> release.state().signed() && release.version().equals(command.version()))) {
            throw ReleaseRefusedException.conflict("There is a release " + command.version() + " already");
        }

        var ranges = ranges(command, all);
        var number = all.stream().mapToInt(Release::number).max().orElse(0) + 1;
        Release release;
        try {
            release = Release.prepare(key, number, command.version(), ranges, command.person(), clock.instant());
        } catch (IllegalArgumentException e) {
            throw ReleaseRefusedException.invalid(e.getMessage());
        }
        if (!releases.insert(release)) {
            throw ReleaseRefusedException.conflict("Another release was prepared at the same time");
        }
        return DomainCommandResponse.successResponse(number);
    }

    private List<ReleaseRange> ranges(PrepareReleaseCommand command, List<Release> all) {
        var repositories = new TreeSet<>(projects.repositoriesOf(command.project()));
        for (var named : new TreeSet<>(union(command.from(), command.commits()))) {
            if (!repositories.contains(named) || targets.find(named).isEmpty()) {
                throw ReleaseRefusedException.invalid(
                        "'%s' is no repository of the project that delivers pull requests".formatted(named));
            }
        }
        var last = lastHeads(all);
        var ranges = new ArrayList<ReleaseRange>();
        var unknown = new ArrayList<String>();
        for (var repository : repositories) {
            var target = targets.find(repository).orElse(null);
            if (target == null) {
                continue;
            }
            var from = last.get(repository);
            var named = command.from().get(repository);
            if (from != null && named != null) {
                throw ReleaseRefusedException.invalid(
                        "A release of '%s' starts where the last signed one ends".formatted(repository));
            }
            if (from == null && named == null) {
                unknown.add(repository);
                continue;
            }
            var commit = command.commits().get(repository);
            ranges.add(ReleaseRange.unread(
                    repository,
                    target.github(),
                    from != null ? from : ReleaseRefs.check(named),
                    commit == null ? null : ReleaseRefs.check(commit)));
        }
        if (!unknown.isEmpty()) {
            throw ReleaseRefusedException.invalid(("Name the commit or tag that the first release of '%s' starts from")
                    .formatted(String.join("' and '", unknown)));
        }
        if (ranges.isEmpty()) {
            throw ReleaseRefusedException.conflict(
                    "No repository of the project delivers pull requests: there is nothing to release");
        }
        return ranges;
    }

    private static List<String> union(Map<String, String> one, Map<String, String> other) {
        var all = new ArrayList<>(one.keySet());
        all.addAll(other.keySet());
        return all;
    }

    /** Where the newest signed release that holds each repository ends. */
    private static Map<String, String> lastHeads(List<Release> newestFirst) {
        var heads = new HashMap<String, String>();
        newestFirst.stream()
                .filter(release -> release.state().signed())
                .flatMap(release -> release.ranges().stream())
                .filter(range -> range.head() != null)
                .forEach(range -> heads.putIfAbsent(range.repository(), range.head()));
        return heads;
    }
}
