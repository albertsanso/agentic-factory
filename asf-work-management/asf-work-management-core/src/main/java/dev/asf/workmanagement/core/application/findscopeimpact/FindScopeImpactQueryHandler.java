package dev.asf.workmanagement.core.application.findscopeimpact;

import dev.asf.workmanagement.core.Backlogs;
import dev.asf.workmanagement.core.IterationPlans;
import dev.asf.workmanagement.core.PlannedProjects;
import dev.asf.workmanagement.core.PlanningRefusedException;
import dev.asf.workmanagement.core.ScopeChanges;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Answers with an {@code Impact}, or a refusal, which is why it promises no type. */
public class FindScopeImpactQueryHandler extends DomainQueryHandler<FindScopeImpactQuery, Object> {

    private final PlannedProjects projects;
    private final Backlogs backlogs;
    private final IterationPlans plans;
    private final ScopeChanges changes;

    public FindScopeImpactQueryHandler(
            PlannedProjects projects,
            Backlogs backlogs,
            IterationPlans plans,
            ScopeChanges changes) {
        this.projects = projects;
        this.backlogs = backlogs;
        this.plans = plans;
        this.changes = changes;
    }

    @Override
    public DomainQueryResponse<Object> handle(FindScopeImpactQuery query) {
        try {
            var project = projects.find(query.project());
            return DomainQueryResponse.sucessResponse(changes.impact(
                    plans.required(project.key(), query.number()),
                    backlogs.of(project.key()),
                    query.requirement(),
                    query.to(),
                    query.cancels()));
        } catch (PlanningRefusedException e) {
            return DomainQueryResponse.failResponse(e.refusal());
        }
    }
}
