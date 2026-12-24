package dev.asf.workmanagement.core.application.recordcoverage;

import dev.asf.agentexecution.api.Specification;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.workmanagement.core.domain.model.CriterionCoverage;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.CoverageRepository;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Reads the last specification once, so that a backlog needs no lookup for each work item. */
public class RecordCoverageCommandHandler extends DomainCommandHandler<RecordCoverageCommand> {

    private static final CriterionCoverage NONE = new CriterionCoverage(false, List.of());

    private final WorkItemRepository workItems;
    private final StageResults results;
    private final CoverageRepository coverage;

    public RecordCoverageCommandHandler(
            WorkItemRepository workItems, StageResults results, CoverageRepository coverage) {
        this.workItems = workItems;
        this.results = results;
        this.coverage = coverage;
    }

    @Override
    public DomainCommandResponse handle(RecordCoverageCommand command) {
        workItems.find(command.workItemId())
                .filter(workItem -> workItem.requirement() != null && workItem.status() == WorkItemStatus.DONE)
                .ifPresent(workItem -> {
                    var reported = reported(results.specifications(workItem.id()));
                    var criteria = new LinkedHashMap<String, CriterionCoverage>();
                    workItem.requirement()
                            .criteria()
                            .forEach(id -> criteria.put(id, reported.getOrDefault(id, NONE)));
                    coverage.record(workItem.id(), criteria);
                });
        return DomainCommandResponse.successResponse(command.workItemId());
    }

    private static Map<String, CriterionCoverage> reported(List<Specification> versions) {
        var found = new LinkedHashMap<String, CriterionCoverage>();
        if (!versions.isEmpty() && versions.getLast().coverage() != null) {
            versions.getLast().coverage().criteria().forEach(criterion -> found.put(
                    criterion.id(),
                    new CriterionCoverage(
                            criterion.state() == Specification.State.COVERED, criterion.tests())));
        }
        return found;
    }
}
