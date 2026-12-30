package dev.asf.changedelivery.core;

import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.ReleaseTraces;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Gathers what other contexts know of the work items of a release. */
public class ReleaseEvidence {

    private final StageResults results;
    private final ReleaseTraces traces;

    public ReleaseEvidence(StageResults results, ReleaseTraces traces) {
        this.results = results;
        this.traces = traces;
    }

    /** One for each work item that the release holds, in the order of its commits. */
    public List<ReleaseItem> of(Release release) {
        var ids = release.workItems();
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<WorkItemId, ReleaseTraces.Trace> found = traces.of(ids).stream()
                .collect(Collectors.toMap(ReleaseTraces.Trace::workItemId, Function.identity()));
        return ids.stream().map(id -> item(id, found.get(id))).toList();
    }

    private ReleaseItem item(WorkItemId id, ReleaseTraces.Trace trace) {
        var versions = results.specifications(id);
        var criteria = versions.isEmpty() ? List.<ReleaseItem.Criterion>of() : criteria(versions.getLast());
        if (trace == null) {
            return new ReleaseItem(id, "", null, null, criteria);
        }
        var requirement = trace.requirement() == null
                ? null
                : new ReleaseItem.Requirement(
                        trace.requirement().number(),
                        trace.requirement().version(),
                        trace.requirement().title());
        return new ReleaseItem(id, trace.description(), requirement, trace.urgentReason(), criteria);
    }

    private static List<ReleaseItem.Criterion> criteria(Specification specification) {
        var coverage = specification.coverage() == null
                ? Map.<String, Specification.CriterionCoverage>of()
                : specification.coverage().criteria().stream()
                        .collect(Collectors.toMap(
                                Specification.CriterionCoverage::id, Function.identity(), (first, _) -> first));
        return specification.criteria().stream()
                .map(criterion -> {
                    var tested = coverage.get(criterion.id());
                    return new ReleaseItem.Criterion(
                            criterion.id(),
                            criterion.text(),
                            tested != null && tested.state() == Specification.State.COVERED,
                            tested == null ? List.of() : tested.tests());
                })
                .toList();
    }
}
