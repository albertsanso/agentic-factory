package dev.asf.workmanagement.core.application.findscopeimpact;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ImpactAnalysis.Impact} of a change that nobody has submitted yet, or fails with a {@code PlanningRefusal}. */
public class FindScopeImpactQuery extends DomainQuery {

    private final String project;
    private final int number;
    private final int requirement;
    private final Integer to;
    private final Map<WorkItemId, Boolean> cancels;

    public FindScopeImpactQuery(
            String project,
            int number,
            int requirement,
            Integer to,
            Map<WorkItemId, Boolean> cancels) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.requirement = requirement;
        this.to = to;
        this.cancels = cancels;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public int requirement() {
        return requirement;
    }

    public Integer to() {
        return to;
    }

    public Map<WorkItemId, Boolean> cancels() {
        return cancels;
    }
}
