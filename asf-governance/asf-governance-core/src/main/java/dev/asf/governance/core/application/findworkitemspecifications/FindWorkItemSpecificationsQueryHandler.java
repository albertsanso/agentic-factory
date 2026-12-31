package dev.asf.governance.core.application.findworkitemspecifications;

import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.governance.core.SpecificationVersion;
import dev.asf.governance.core.domain.model.Decision;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.workmanagement.api.BriefView;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Decisions belong to a version by its run and not by its digest: two versions can have the same text. */
public class FindWorkItemSpecificationsQueryHandler
        extends DomainQueryHandler<FindWorkItemSpecificationsQuery, List<SpecificationVersion>> {

    private final StageResults results;
    private final GateRepository gates;
    private final WorkItemApi workItems;

    public FindWorkItemSpecificationsQueryHandler(StageResults results, GateRepository gates, WorkItemApi workItems) {
        this.results = results;
        this.gates = gates;
        this.workItems = workItems;
    }

    @Override
    public DomainQueryResponse<List<SpecificationVersion>> handle(FindWorkItemSpecificationsQuery query) {
        if (workItems.find(query.workItemId()).isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        var specifications = results.specifications(query.workItemId());
        if (specifications.isEmpty()) {
            return DomainQueryResponse.sucessResponse(List.of());
        }
        var ofSpecifications = gates.findByWorkItem(query.workItemId()).stream()
                .filter(gate -> gate.subject() == GateSubject.SPECIFICATION)
                .toList();
        var brief = specifications.stream().anyMatch(specification -> specification.runId() == null)
                ? workItems.brief(query.workItemId())
                : Optional.<BriefView>empty();
        return DomainQueryResponse.sucessResponse(specifications.stream()
                // The brief of a campaign has no run and no gate: the start of the campaign approved it.
                .map(specification -> specification.runId() == null
                        ? new SpecificationVersion(
                                specification,
                                brief.map(BriefView::approvedBy).orElse(null),
                                brief.map(BriefView::approvedAt).orElse(null))
                        : version(specification, ofSpecifications))
                .toList());
    }

    private static SpecificationVersion version(Specification specification, List<Gate> gates) {
        return gates.stream()
                .filter(gate -> gate.runId().equals(specification.runId())
                        && gate.changeDigest().equals(specification.sha256()))
                .flatMap(gate -> gate.decisions().stream())
                .filter(Decision::approved)
                .findFirst()
                .map(decision -> new SpecificationVersion(specification, decision.approver(), decision.decidedAt()))
                .orElseGet(() -> new SpecificationVersion(specification, null, null));
    }
}
