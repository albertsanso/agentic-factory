package dev.asf.workmanagement.core.application.findreleasetraces;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.ReleaseTrace;
import dev.asf.workmanagement.core.domain.model.RequirementLink;
import dev.asf.workmanagement.core.domain.model.ScopeDecision;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReleaseTracesQueryHandler extends DomainQueryHandler<FindReleaseTracesQuery, List<ReleaseTrace>> {

    private final WorkItemRepository workItems;
    private final RequirementRepository requirements;
    private final IterationRepository iterations;

    public FindReleaseTracesQueryHandler(
            WorkItemRepository workItems, RequirementRepository requirements, IterationRepository iterations) {
        this.workItems = workItems;
        this.requirements = requirements;
        this.iterations = iterations;
    }

    @Override
    public DomainQueryResponse<List<ReleaseTrace>> handle(FindReleaseTracesQuery query) {
        return DomainQueryResponse.sucessResponse(query.workItemIds().stream()
                .map(id -> workItems.find(id).map(this::trace).orElse(null))
                .filter(Objects::nonNull)
                .toList());
    }

    private ReleaseTrace trace(WorkItem workItem) {
        var link = workItem.requirement();
        return new ReleaseTrace(
                workItem.id(),
                workItem.description(),
                workItems.findRequester(workItem.intentId()).orElse(null),
                workItem.urgentReason(),
                link == null ? null : requirement(workItem.project(), link),
                link == null || link.iteration() == null ? null : iteration(workItem.project(), link));
    }

    private ReleaseTrace.Requirement requirement(String project, RequirementLink link) {
        var version = requirements.find(project, link.requirement())
                .flatMap(found -> found.version(link.version()))
                .orElseThrow(() -> new IllegalStateException("Version %d of requirement %d of %s is missing"
                        .formatted(link.version(), link.requirement(), project)));
        return new ReleaseTrace.Requirement(
                link.requirement(),
                link.version(),
                version.content().title(),
                link.slice(),
                version.content().criteria().stream()
                        .filter(criterion -> link.criteria().contains(criterion.id()))
                        .toList());
    }

    private ReleaseTrace.Iteration iteration(String project, RequirementLink link) {
        var decisions = new ArrayList<ScopeDecision>();
        iterations.findIteration(project, link.iteration())
                .map(iteration -> iteration.submission())
                .ifPresent(submission -> decisions.addAll(submission.decisions()));
        iterations.changes(project, link.iteration()).stream()
                .filter(change -> change.requirement() == link.requirement())
                .forEach(change -> decisions.addAll(change.submission().decisions()));
        return new ReleaseTrace.Iteration(link.iteration(), decisions);
    }
}
