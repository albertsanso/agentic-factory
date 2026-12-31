package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.CriterionCoverage;
import dev.asf.workmanagement.core.domain.model.RequirementLink;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.util.Map;

/**
 * A work item of a requirement. {@code coverage} has an entry for each criterion that it serves once it is done and
 * its coverage was recorded, and is empty before.
 */
public record RequirementWork(
        WorkItemId id, RequirementLink link, String title, WorkItemStatus status, Map<String, CriterionCoverage> coverage,
        String deployedIn) {

    public RequirementWork {
        coverage = Map.copyOf(coverage);
    }

    /** Work that is not known to be in production. */
    public RequirementWork(
            WorkItemId id, RequirementLink link, String title, WorkItemStatus status,
            Map<String, CriterionCoverage> coverage) {
        this(id, link, title, status, coverage, null);
    }

    /** Whether it reached production, in the release that {@code deployedIn} names. */
    public boolean inProduction() {
        return deployedIn != null;
    }

    public boolean cancelled() {
        return status == WorkItemStatus.CANCELLED;
    }

    /** Done, with its coverage recorded. */
    public boolean done() {
        return status == WorkItemStatus.DONE && coverage.keySet().containsAll(link.criteria());
    }

    /** Not over yet. */
    public boolean live() {
        return !cancelled() && !done();
    }

    boolean covers(String criterion) {
        return done() && coverage.containsKey(criterion) && coverage.get(criterion).covered();
    }
}
